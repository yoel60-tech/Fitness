package com.fitness.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fitness.app.feature.auth.AuthScreen
import com.fitness.app.feature.auth.AuthViewModel
import com.fitness.app.feature.charts.ChartsScreen
import com.fitness.app.feature.charts.ChartsViewModel
import com.fitness.app.feature.family.FamilyScreen
import com.fitness.app.feature.goals.GoalCalendarScreen
import com.fitness.app.feature.goals.GoalCalendarViewModel
import com.fitness.app.feature.family.FamilyViewModel
import com.fitness.app.feature.meal.AddMealScreen
import com.fitness.app.feature.meal.AddMealViewModel
import com.fitness.app.feature.measurements.MeasurementsScreen
import com.fitness.app.feature.measurements.MeasurementsViewModel
import com.fitness.app.feature.saved.SavedScreen
import com.fitness.app.feature.saved.SavedMealsViewModel
import com.fitness.app.feature.saveditems.SavedItemsViewModel
import com.fitness.app.feature.settings.SettingsScreen
import com.fitness.app.feature.settings.SettingsViewModel
import com.fitness.app.feature.terms.TermsScreen
import com.fitness.app.feature.workouts.ExternalWorkoutPrompt
import com.fitness.app.feature.workouts.externalWorkoutFrom
import com.fitness.app.feature.today.TodayScreen
import com.fitness.app.feature.today.TodayViewModel
import com.fitness.app.reminder.MeasurementReminder
import com.fitness.app.ui.theme.FitnessTheme
import com.fitness.core.AppContainer

object Routes {
    const val AUTH = "auth"
    const val FAMILY = "family"
    const val TODAY = "today"
    const val ADD_MEAL = "meal"
    const val EDIT_MEAL = "meal/{entryId}"
    const val SAVED = "saved"
    /**
     * A new meal seeded with one saved item. Kept off the "meal/..." prefix so
     * it can never be mistaken for [EDIT_MEAL]'s entryId argument.
     */
    const val MEAL_FROM_ITEM = "newMealFromItem/{itemId}"
    const val MEAL_FROM_MEAL = "newMealFromMeal/{mealId}"
    const val CHARTS = "charts"
    const val SETTINGS = "settings"
    const val TERMS = "terms"
    const val MEASUREMENTS = "measurements"
    const val GOALS = "goals"
    const val WORKOUTS = "workouts"

    fun editMeal(entryId: String) = "meal/$entryId"

    fun mealFromItem(itemId: String) = "newMealFromItem/$itemId"

    fun mealFromMeal(mealId: String) = "newMealFromMeal/$mealId"
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FitnessApp).container

        // Re-arm the weekly reminder. WorkManager normally survives on its
        // own, but not a cleared app storage or a changed device clock, and
        // this call is cheap enough to make that nobody's problem.
        MeasurementReminder.sync(this)

        // Where the notification wants us, if we were opened by one. Read once
        // here rather than in composition so a configuration change doesn't
        // navigate a second time.
        // Health Connect's "why does this app want this" link lands on the policy.
        val openRoute = when (intent?.action) {
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE",
            "android.intent.action.VIEW_PERMISSION_USAGE",
            -> Routes.TERMS
            else -> intent?.getStringExtra(EXTRA_OPEN_ROUTE)
        }

        val externalWorkout = externalWorkoutFrom(intent)

        setContent {
            FitnessTheme {
                FitnessNavHost(container, openRoute)
                externalWorkout?.let { ExternalWorkoutPrompt(container, it) }
            }
        }
    }

    companion object {
        /** Set by the measurement reminder to open straight onto its screen. */
        const val EXTRA_OPEN_ROUTE = "com.fitness.app.OPEN_ROUTE"
    }
}

@Composable
private fun FitnessNavHost(container: AppContainer, openRoute: String? = null) {
    val navController = rememberNavController()

    // Signed-out users land on auth; everyone else goes straight to today.
    val start = if (container.currentUserId == null) Routes.AUTH else Routes.TODAY

    // Opened from a notification. Guarded on the start destination so a
    // signed-out user is not dropped past the auth screen.
    LaunchedEffect(openRoute) {
        if (openRoute != null && (start != Routes.AUTH || openRoute == Routes.TERMS)) {
            navController.navigate(openRoute)
        }
    }

    NavHost(navController = navController, startDestination = start) {

        composable(Routes.AUTH) {
            AuthScreen(
                viewModel = viewModel<AuthViewModel>(),
                onOpenTerms = { navController.navigate(Routes.TERMS) },
                onSignedIn = {
                    navController.navigate(Routes.FAMILY) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.FAMILY) {
            var checked by remember { mutableStateOf(false) }

            // Someone who already belongs to a family shouldn't see this screen.
            LaunchedEffect(Unit) {
                val userId = container.currentUserId
                val profile = userId?.let { runCatching { container.profiles.get(it) }.getOrNull() }
                if (profile?.familyId != null) {
                    navController.navigate(Routes.TODAY) {
                        popUpTo(Routes.FAMILY) { inclusive = true }
                    }
                } else {
                    checked = true
                }
            }

            if (checked) {
                FamilyScreen(
                    viewModel = viewModel(factory = FamilyViewModel.factory(container)),
                    onDone = {
                        navController.navigate(Routes.TODAY) {
                            popUpTo(Routes.FAMILY) { inclusive = true }
                        }
                    },
                )
            }
        }

        composable(Routes.TODAY) {
            val context = androidx.compose.ui.platform.LocalContext.current
            TodayScreen(
                viewModel = viewModel(factory = TodayViewModel.factory(container, context)),
                onAddMeal = { navController.navigate(Routes.ADD_MEAL) },
                onEditEntry = { navController.navigate(Routes.editMeal(it)) },
                onOpenSaved = { navController.navigate(Routes.SAVED) },
                onOpenCharts = { navController.navigate(Routes.CHARTS) },
                onOpenMeasurements = { navController.navigate(Routes.MEASUREMENTS) },
                onOpenGoals = { navController.navigate(Routes.GOALS) },
                onOpenWorkouts = { navController.navigate(Routes.WORKOUTS) },
                onComposeFrom = { entry ->
                    navController.navigate(
                        if (entry.isMeal) Routes.mealFromMeal(entry.id)
                        else Routes.mealFromItem(entry.id),
                    )
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }

        composable(Routes.ADD_MEAL) {
            AddMealScreen(
                viewModel = viewModel(factory = AddMealViewModel.factory(container)),
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.EDIT_MEAL,
            arguments = listOf(navArgument("entryId") { type = NavType.StringType }),
        ) { backStackEntry ->
            AddMealScreen(
                viewModel = viewModel(factory = AddMealViewModel.factory(container)),
                entryId = backStackEntry.arguments?.getString("entryId"),
                onClose = { navController.popBackStack() },
            )
        }

        composable(Routes.SAVED) {
            SavedScreen(
                mealsViewModel = viewModel(factory = SavedMealsViewModel.factory(container)),
                itemsViewModel = viewModel(factory = SavedItemsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
                onOpenAsMeal = { navController.navigate(Routes.mealFromItem(it)) },
            )
        }

        composable(
            route = Routes.MEAL_FROM_MEAL,
            arguments = listOf(navArgument("mealId") { type = NavType.StringType }),
        ) { backStackEntry ->
            AddMealScreen(
                viewModel = viewModel(factory = AddMealViewModel.factory(container)),
                savedMealId = backStackEntry.arguments?.getString("mealId"),
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.MEAL_FROM_ITEM,
            arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
        ) { backStackEntry ->
            AddMealScreen(
                viewModel = viewModel(factory = AddMealViewModel.factory(container)),
                savedItemId = backStackEntry.arguments?.getString("itemId"),
                onClose = { navController.popBackStack() },
            )
        }

        composable(Routes.CHARTS) {
            ChartsScreen(
                viewModel = viewModel(factory = ChartsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
                onOpenGoals = { navController.navigate(Routes.GOALS) },
            )
        }

        composable(Routes.GOALS) {
            GoalCalendarScreen(
                viewModel = viewModel(factory = GoalCalendarViewModel.factory(container)),
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.MEASUREMENTS) {
            MeasurementsScreen(
                viewModel = viewModel(factory = MeasurementsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.WORKOUTS) {
            com.fitness.app.feature.workouts.WorkoutsScreen(
                viewModel = viewModel(factory = com.fitness.app.feature.workouts.WorkoutsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.TERMS) {
            TermsScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            val context = androidx.compose.ui.platform.LocalContext.current
            SettingsScreen(
                viewModel = viewModel(factory = SettingsViewModel.factory(container, context)),
                onBack = { navController.popBackStack() },
                onOpenMeasurements = { navController.navigate(Routes.MEASUREMENTS) },
                onOpenTerms = { navController.navigate(Routes.TERMS) },
                onOpenFamily = { navController.navigate(Routes.FAMILY) },
                onSignedOut = {
                    navController.navigate(Routes.AUTH) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}
