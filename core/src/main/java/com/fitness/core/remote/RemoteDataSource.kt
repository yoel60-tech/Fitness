package com.fitness.core.remote

import com.fitness.core.model.Family
import com.fitness.core.model.MealEntry
import com.fitness.core.model.MealEntryItem
import com.fitness.core.model.ParseMealRequest
import com.fitness.core.model.ParseMealResponse
import com.fitness.core.model.ParseTurn
import com.fitness.core.model.Profile
import com.fitness.core.model.SavedMeal
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.ktor.client.call.body
import io.ktor.client.request.setBody
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Every call here goes out with the signed-in user's JWT, so the database's RLS
 * policies — not this class — decide what is visible and writable.
 */
class RemoteDataSource(
    private val supabase: io.github.jan.supabase.SupabaseClient = SupabaseProvider.client,
) {

    // ---- auth ----

    suspend fun signInWithGoogle(idToken: String) {
        supabase.auth.signInWith(IDToken) {
            this.idToken = idToken
            provider = Google
        }
    }

    suspend fun signOut() = supabase.auth.signOut()

    // ---- family ----

    suspend fun createFamily(name: String): String =
        supabase.postgrest.rpc(
            "create_family",
            buildJsonObject { put("p_name", JsonPrimitive(name)) },
        ).data.trim('"')

    suspend fun createInvite(): String =
        supabase.postgrest.rpc("create_invite").data.trim('"')

    suspend fun redeemInvite(code: String): String =
        supabase.postgrest.rpc(
            "redeem_invite",
            buildJsonObject { put("p_code", JsonPrimitive(code)) },
        ).data.trim('"')

    suspend fun family(familyId: String): Family? =
        supabase.from("families").select {
            filter { eq("id", familyId) }
        }.decodeSingleOrNull()

    // ---- profile ----

    suspend fun profile(userId: String): Profile? =
        supabase.from("profiles").select {
            filter { eq("id", userId) }
        }.decodeSingleOrNull()

    suspend fun familyProfiles(familyId: String): List<Profile> =
        supabase.from("profiles").select {
            filter { eq("family_id", familyId) }
        }.decodeList()

    suspend fun updateGoals(userId: String, calories: Int?, protein: Int?) {
        supabase.from("profiles").update(
            buildJsonObject {
                put("daily_calorie_goal", JsonPrimitive(calories))
                put("daily_protein_goal", JsonPrimitive(protein))
            }
        ) {
            filter { eq("id", userId) }
        }
    }

    suspend fun updateDisplayName(userId: String, name: String) {
        supabase.from("profiles").update(
            buildJsonObject { put("display_name", JsonPrimitive(name)) }
        ) {
            filter { eq("id", userId) }
        }
    }

    // ---- meals ----

    suspend fun entriesBetween(userId: String, fromIso: String, toIso: String): List<MealEntry> =
        supabase.from("meal_entries").select {
            filter {
                eq("user_id", userId)
                gte("eaten_at", fromIso)
                lt("eaten_at", toIso)
            }
            order("eaten_at", io.github.jan.supabase.postgrest.query.Order.ASCENDING)
        }.decodeList()

    suspend fun itemsFor(entryIds: List<String>): List<MealEntryItem> {
        if (entryIds.isEmpty()) return emptyList()
        return supabase.from("meal_entry_items").select {
            filter { isIn("entry_id", entryIds) }
        }.decodeList()
    }

    suspend fun upsertEntry(entry: MealEntry, items: List<MealEntryItem>) {
        supabase.from("meal_entries").upsert(entry)
        // Replace the breakdown so an edit can't leave stale rows behind.
        supabase.from("meal_entry_items").delete {
            filter { eq("entry_id", entry.id) }
        }
        if (items.isNotEmpty()) {
            supabase.from("meal_entry_items").upsert(items)
        }
    }

    suspend fun deleteEntry(entryId: String) {
        supabase.from("meal_entries").delete {
            filter { eq("id", entryId) }
        }
    }

    // ---- saved meals ----

    /** RLS returns the user's own meals plus anything shared inside the family. */
    suspend fun savedMeals(): List<SavedMeal> =
        supabase.from("saved_meals").select().decodeList()

    suspend fun upsertSavedMeal(meal: SavedMeal) {
        supabase.from("saved_meals").upsert(meal)
    }

    suspend fun deleteSavedMeal(id: String) {
        supabase.from("saved_meals").delete {
            filter { eq("id", id) }
        }
    }

    // ---- AI parsing ----

    suspend fun parseMeal(text: String, history: List<ParseTurn> = emptyList()): ParseMealResponse =
        supabase.functions.invoke("parse-meal") {
            setBody(ParseMealRequest(text = text, history = history))
        }.body()

    suspend fun exportXlsx(fromIso: String, toIso: String, timeZone: String): ByteArray =
        supabase.functions.invoke("export-xlsx") {
            setBody(
                buildJsonObject {
                    put("from", JsonPrimitive(fromIso))
                    put("to", JsonPrimitive(toIso))
                    put("time_zone", JsonPrimitive(timeZone))
                }
            )
        }.body()
}
