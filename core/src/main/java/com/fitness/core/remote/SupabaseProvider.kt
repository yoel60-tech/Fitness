package com.fitness.core.remote

import com.fitness.core.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import kotlinx.serialization.json.Json

/**
 * Single Supabase client for the process. Values come from BuildConfig, which is
 * populated from local.properties — nothing secret is committed.
 */
object SupabaseProvider {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY,
        ) {
            install(Auth)
            install(Postgrest)
            install(Functions)
            defaultSerializer = io.github.jan.supabase.serializer.KotlinXSerializer(json)
        }
    }

    /** Null until the user signs in; every repository call needs it. */
    val currentUserId: String?
        get() = client.auth.currentUserOrNull()?.id
}
