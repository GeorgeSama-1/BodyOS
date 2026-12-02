package com.example.ui.navigation

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.AppContainer
import com.example.ui.ai.AiAssistantScreen
import com.example.ui.ai.AiAssistantViewModel
import com.example.ui.components.bodyOsScreenBackdrop
import com.example.ui.nutrition.NutritionScreen
import com.example.ui.nutrition.NutritionViewModel
import com.example.ui.profile.DataSyncScreen
import com.example.ui.profile.DataSyncViewModel
import com.example.ui.profile.ProfileScreen
import com.example.ui.profile.ProfileViewModel
import com.example.ui.theme.BodyOsThemeTokens
import com.example.ui.today.TodayScreen
import com.example.ui.today.TodayViewModel
import com.example.ui.training.ActiveWorkoutScreen
import com.example.ui.training.ActiveWorkoutViewModel
import com.example.ui.training.AdaptiveRulesScreen
import com.example.ui.training.AdaptiveRulesViewModel
import com.example.ui.training.RunningDetailScreen
import com.example.ui.training.RunningDetailViewModel
import com.example.ui.training.TrainingScreen
import com.example.ui.training.TrainingViewModel
import com.example.ui.trends.TrendsScreen
import com.example.ui.trends.TrendsViewModel
import com.example.ui.trends.WeeklyReviewScreen
import com.example.ui.trends.WeeklyReviewViewModel

object BodyOsRoutes {
    const val TODAY = "today"
    const val TRAINING = "training"
    const val NUTRITION = "nutrition"
    const val TRENDS = "trends"
    const val PROFILE = "profile"
    const val ACTIVE_WORKOUT = "active_workout/{sessionId}"
    const val WEEKLY_REVIEW = "weekly_review"
    const val RUNNING_DETAIL = "running_detail/{runId}"
    const val DATA_SYNC = "data_sync"
    const val ADAPTIVE_RULES = "adaptive_rules"
    const val AI_ASSISTANT = "ai_assistant?skillId={skillId}"

    fun activeWorkout(sessionId: String) = "active_workout/$sessionId"
    fun runningDetail(runId: String) = "running_detail/$runId"
    fun aiAssistant(skillId: String? = null) =
        if (skillId.isNullOrBlank()) "ai_assistant" else "ai_assistant?skillId=$skillId"
}

private data class TopLevelDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopLevelDestinations = listOf(
    TopLevelDestination(BodyOsRoutes.TODAY, "今日", Icons.Filled.Home, Icons.Outlined.Home, "nav_today"),
    TopLevelDestination(BodyOsRoutes.TRAINING, "训练", Icons.Filled.FitnessCenter, Icons.Outlined.FitnessCenter, "nav_training"),
    TopLevelDestination(BodyOsRoutes.NUTRITION, "饮食", Icons.Filled.Restaurant, Icons.Outlined.Restaurant, "nav_nutrition"),
    TopLevelDestination(BodyOsRoutes.TRENDS, "趋势", Icons.AutoMirrored.Filled.ShowChart, Icons.AutoMirrored.Outlined.ShowChart, "nav_trends"),
    TopLevelDestination(BodyOsRoutes.PROFILE, "我的", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile")
)

@Composable
fun BodyOsRoot(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isTopLevel = TopLevelDestinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }
    val surfaceTokens = BodyOsThemeTokens.surface

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .bodyOsScreenBackdrop(),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (isTopLevel) {
                Column {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = surfaceTokens.navBarBorder
                    )
                    NavigationBar(
                        containerColor = surfaceTokens.navBarBackground,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        val navItemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = if (surfaceTokens.isDark) 0.14f else 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TopLevelDestinations.forEach { dest ->
                            val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(dest.route) },
                                colors = navItemColors,
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BodyOsRoutes.TODAY,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(BodyOsRoutes.TODAY) {
                val vm: TodayViewModel = viewModel(factory = TodayViewModel.Factory(container))
                TodayScreen(
                    viewModel = vm,
                    onNavigateToActiveWorkout = { sessionId ->
                        navController.navigate(BodyOsRoutes.activeWorkout(sessionId))
                    },
                    onNavigateToNutrition = { navigateTopLevel(BodyOsRoutes.NUTRITION) },
                    onNavigateToTraining = { navigateTopLevel(BodyOsRoutes.TRAINING) },
                    onNavigateToPlanManager = { navigateTopLevel(BodyOsRoutes.PROFILE) },
                    onNavigateToWeeklyReview = { navController.navigate(BodyOsRoutes.WEEKLY_REVIEW) },
                    onNavigateToAiAssistant = { skillId -> navController.navigate(BodyOsRoutes.aiAssistant(skillId)) }
                )
            }
            composable(BodyOsRoutes.TRAINING) {
                val vm: TrainingViewModel = viewModel(factory = TrainingViewModel.Factory(container))
                TrainingScreen(
                    viewModel = vm,
                    onNavigateToActiveWorkout = { sessionId ->
                        navController.navigate(BodyOsRoutes.activeWorkout(sessionId))
                    },
                    onNavigateToRunningDetail = { runId ->
                        navController.navigate(BodyOsRoutes.runningDetail(runId))
                    },
                    onNavigateToDataSync = { navController.navigate(BodyOsRoutes.DATA_SYNC) },
                    onNavigateToAdaptiveRules = { navController.navigate(BodyOsRoutes.ADAPTIVE_RULES) }
                )
            }
            composable(BodyOsRoutes.NUTRITION) {
                val vm: NutritionViewModel = viewModel(factory = NutritionViewModel.Factory(container))
                NutritionScreen(viewModel = vm)
            }
            composable(BodyOsRoutes.TRENDS) {
                val vm: TrendsViewModel = viewModel(factory = TrendsViewModel.Factory(container))
                TrendsScreen(
                    viewModel = vm,
                    onNavigateToWeeklyReview = { navController.navigate(BodyOsRoutes.WEEKLY_REVIEW) },
                    onNavigateToAiAssistant = { skillId -> navController.navigate(BodyOsRoutes.aiAssistant(skillId)) }
                )
            }
            composable(BodyOsRoutes.PROFILE) {
                val vm: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory(container))
                ProfileScreen(
                    viewModel = vm,
                    onNavigateToDataSync = { navController.navigate(BodyOsRoutes.DATA_SYNC) },
                    onNavigateToAdaptiveRules = { navController.navigate(BodyOsRoutes.ADAPTIVE_RULES) },
                    onNavigateToAiAssistant = { navController.navigate(BodyOsRoutes.aiAssistant()) }
                )
            }
            composable(BodyOsRoutes.WEEKLY_REVIEW) {
                val vm: WeeklyReviewViewModel = viewModel(factory = WeeklyReviewViewModel.Factory(container))
                WeeklyReviewScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToAiWeeklyReview = {
                        navController.navigate(BodyOsRoutes.aiAssistant("weekly-review"))
                    }
                )
            }
            composable(
                route = BodyOsRoutes.ACTIVE_WORKOUT,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType })
            ) { entry ->
                val sessionId = entry.arguments?.getString("sessionId") ?: return@composable
                val vm: ActiveWorkoutViewModel = viewModel(
                    key = "active_workout_$sessionId",
                    factory = ActiveWorkoutViewModel.Factory(container, sessionId)
                )
                ActiveWorkoutScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = BodyOsRoutes.RUNNING_DETAIL,
                arguments = listOf(navArgument("runId") { type = NavType.StringType })
            ) { entry ->
                val runId = entry.arguments?.getString("runId") ?: return@composable
                val vm: RunningDetailViewModel = viewModel(
                    key = "running_detail_$runId",
                    factory = RunningDetailViewModel.Factory(container, runId)
                )
                RunningDetailScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(BodyOsRoutes.DATA_SYNC) {
                val vm: DataSyncViewModel = viewModel(factory = DataSyncViewModel.Factory(container))
                DataSyncScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(BodyOsRoutes.ADAPTIVE_RULES) {
                val vm: AdaptiveRulesViewModel = viewModel(factory = AdaptiveRulesViewModel.Factory(container))
                AdaptiveRulesScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = BodyOsRoutes.AI_ASSISTANT,
                arguments = listOf(
                    navArgument("skillId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val skillId = entry.arguments?.getString("skillId")
                val vm: AiAssistantViewModel = viewModel(factory = AiAssistantViewModel.Factory(container))
                AiAssistantScreen(
                    viewModel = vm,
                    initialSkillId = skillId,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
