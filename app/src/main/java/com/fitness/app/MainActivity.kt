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
import com.fitness.app.feature.family.FamilyViewModel
import com.fitness.app.feature.meal.AddMealScreen
import com.fitness.app.feature.meal.AddMealViewModel
import com.fitness.app.feature.saved.SavedMealsScreen
import com.fitness.app.feature.saved.SavedMealsViewModel
import com.fitness.app.feature.settings.SettingsScreen
import com.fitness.app.feature.settings.SettingsViewModel
import com.fitness.app.feature.terms.TermsScreen
import com.fitness.app.feature.today.TodayScreen
import com.fitness.app.feature.today.TodayViewModel
import com.fitness.app.ui.theme.FitnessTheme
import com.fitness.core.AppContainer

object Routes {
    const val AUTH = "auth"
    const val FAMILY = "family"
    const val TODAY = "today"
    const val ADD_MEAL = "meal"
    const val EDIT_MEAL = "meal/{entryId}"
    const val SAVED = "saved"
    const val CHARTS = "charts"
    const val SETTINGS = "settings"
    const val TERMS = "terms"

    fun editMeal(entryId: String) = "meal/$entryId"
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as FitnessApp).container

        setContent {
            FitnessTheme {
                FitnessNavHost(container)
            }
        }
    }
}

@Composable
private fun FitnessNavHost(container: AppContainer) {
    val navController = rememberNavController()

    // Signed-out users land on auth; everyone else goes straight to today.
    val start = if (container.currentUserId == null) Routes.AUTH else Routes.TODAY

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
            SavedMealsScreen(
                viewModel = viewModel(factory = SavedMealsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.CHARTS) {
            ChartsScreen(
                viewModel = viewModel(factory = ChartsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.TERMS) {
            TermsScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = viewModel(factory = SettingsViewModel.factory(container)),
                onBack = { navController.popBackStack() },
                onOpenTerms = { navController.navigate(Routes.TERMS) },
                onSignedOut = {
                    navController.navigate(Routes.AUTH) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}
