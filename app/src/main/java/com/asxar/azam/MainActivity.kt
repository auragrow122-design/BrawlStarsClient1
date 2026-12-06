package com.asxar.azam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.launcher.BrawlStarsLauncher
import com.asxar.azam.overlay.FloatingPanelService
import com.asxar.azam.performance.Force120FpsManager
import com.asxar.azam.projection.ScreenDetectionService
import com.asxar.azam.ui.screens.AboutScreen
import com.asxar.azam.ui.screens.GamePanelModule
import com.asxar.azam.ui.screens.GamePanelScreen
import com.asxar.azam.ui.screens.MainMenuScreen
import com.asxar.azam.ui.screens.SettingsScreen
import com.asxar.azam.ui.screens.panels.AdvancedSettingsPanel
import com.asxar.azam.ui.screens.panels.AiScreenAnalysisPanel
import com.asxar.azam.ui.screens.panels.AimTrainingPanel
import com.asxar.azam.ui.screens.panels.CustomInterfacePanel
import com.asxar.azam.ui.screens.panels.Force120FpsPanel
import com.asxar.azam.ui.screens.panels.LegitModePanel
import com.asxar.azam.ui.screens.panels.PerformanceMonitorPanel
import com.asxar.azam.ui.screens.panels.PlayerStatisticsPanel
import com.asxar.azam.ui.screens.panels.ScreenDetectionPanel
import com.asxar.azam.ui.screens.panels.TrainingClientPanel
import com.asxar.azam.ui.screens.panels.TriggerBotSimPanel
import com.asxar.azam.ui.screens.panels.VisualOverlayPanel
import com.asxar.azam.ui.theme.AsxarAzamTheme
import com.asxar.azam.ui.theme.AsxarColors

class MainActivity : ComponentActivity() {

    private val pendingRouteState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRouteState.value = intent?.getStringExtra("open_route")

        val darkBarColor = AsxarColors.DeepBlack.toArgb()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(darkBarColor),
            navigationBarStyle = SystemBarStyle.dark(darkBarColor)
        )

        val prefs = AppPreferences.getInstance(applicationContext)

        setContent {
            val state by prefs.state.collectAsStateWithLifecycle()

            var hasOverlayPerm by remember {
                mutableStateOf(BrawlStarsLauncher.hasOverlayPermission(this))
            }
            var brawlStarsInstalled by remember {
                mutableStateOf(BrawlStarsLauncher.isBrawlStarsInstalled(this))
            }

            LaunchedEffect(
                state.force120FpsEnabled,
                state.fps120ModeEnabled,
                state.experimental60HzMode
            ) {
                val active = state.force120FpsEnabled || state.fps120ModeEnabled
                Force120FpsManager.applyForce120Fps(
                    activity = this@MainActivity,
                    enable = active,
                    experimental60Hz = state.experimental60HzMode
                )
            }

            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                hasOverlayPerm = BrawlStarsLauncher.hasOverlayPermission(this@MainActivity)
                brawlStarsInstalled = BrawlStarsLauncher.isBrawlStarsInstalled(this@MainActivity)
            }

            AsxarAzamTheme(accentTheme = state.accentTheme) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AsxarColors.DeepBlack)
                        .systemBarsPadding()
                ) {
                    AsxarNavHost(
                        prefs = prefs,
                        hasOverlayPermission = hasOverlayPerm,
                        brawlStarsInstalled = brawlStarsInstalled,
                        pendingRoute = pendingRouteState.value,
                        onClearPendingRoute = { pendingRouteState.value = null },
                        onExitApp = {
                            Force120FpsManager.applyForce120Fps(this@MainActivity, false, false)
                            ScreenDetectionService.stop(this@MainActivity)
                            FloatingPanelService.stop(this@MainActivity)
                            finishAndRemoveTask()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val route = intent.getStringExtra("open_route")
        if (!route.isNullOrBlank()) {
            pendingRouteState.value = route
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            Force120FpsManager.applyForce120Fps(this, false, false)
        }
        super.onDestroy()
    }
}

@Composable
private fun AsxarNavHost(
    prefs: AppPreferences,
    hasOverlayPermission: Boolean,
    brawlStarsInstalled: Boolean,
    pendingRoute: String?,
    onClearPendingRoute: () -> Unit,
    onExitApp: () -> Unit
) {
    val navController = rememberNavController()
    val state by prefs.state.collectAsStateWithLifecycle()
    val transitionDuration = if (state.performanceModeEnabled) 60 else 180

    LaunchedEffect(pendingRoute) {
        if (!pendingRoute.isNullOrBlank()) {
            navController.navigate(pendingRoute) {
                launchSingleTop = true
            }
            onClearPendingRoute()
        }
    }

    NavHost(
        navController = navController,
        startDestination = "main_menu",
        enterTransition = { fadeIn(animationSpec = tween(transitionDuration)) },
        exitTransition = { fadeOut(animationSpec = tween(transitionDuration)) }
    ) {
        composable("main_menu") {
            MainMenuScreen(
                state = state,
                prefs = prefs,
                hasOverlayPermission = hasOverlayPermission,
                brawlStarsInstalled = brawlStarsInstalled,
                onOpenScreenDetection = { navController.navigate(GamePanelModule.SCREEN_DETECTION.route) },
                onOpenForce120Fps = { navController.navigate(GamePanelModule.FORCE_120_FPS.route) },
                onOpenGamePanel = { navController.navigate("game_panel") },
                onOpenTriggerBot = { navController.navigate(GamePanelModule.TRIGGER_BOT.route) },
                onOpenTrainingClient = { navController.navigate(GamePanelModule.TRAINING_CLIENT.route) },
                onOpenSettings = { navController.navigate("settings") },
                onOpenAbout = { navController.navigate("about") },
                onExitApp = onExitApp
            )
        }

        composable("game_panel") {
            GamePanelScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onSelectModule = { module -> navController.navigate(module.route) }
            )
        }

        composable("settings") {
            SettingsScreen(
                state = state,
                prefs = prefs,
                hasOverlayPermission = hasOverlayPermission,
                onBack = { navController.popBackStack() }
            )
        }

        composable("about") {
            AboutScreen(
                state = state,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.LEGIT_MODE.route) {
            LegitModePanel(
                state = state,
                prefs = prefs,
                hasOverlayPermission = hasOverlayPermission,
                brawlStarsInstalled = brawlStarsInstalled,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.AI_SCREEN_ANALYSIS.route) {
            AiScreenAnalysisPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.VISUAL_OVERLAY.route) {
            VisualOverlayPanel(
                state = state,
                prefs = prefs,
                hasOverlayPermission = hasOverlayPermission,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.AIM_TRAINING.route) {
            AimTrainingPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.PLAYER_STATISTICS.route) {
            PlayerStatisticsPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.PERFORMANCE_MONITOR.route) {
            PerformanceMonitorPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.CUSTOM_INTERFACE.route) {
            CustomInterfacePanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.ADVANCED_SETTINGS.route) {
            AdvancedSettingsPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.TRIGGER_BOT.route) {
            TriggerBotSimPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.FORCE_120_FPS.route) {
            Force120FpsPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.SCREEN_DETECTION.route) {
            ScreenDetectionPanel(
                state = state,
                prefs = prefs,
                hasOverlayPermission = hasOverlayPermission,
                onBack = { navController.popBackStack() }
            )
        }

        composable(GamePanelModule.TRAINING_CLIENT.route) {
            TrainingClientPanel(
                state = state,
                prefs = prefs,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
