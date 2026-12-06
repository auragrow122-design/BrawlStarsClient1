package com.asxar.azam.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AccentTheme(val label: String) {
    RED_PURPLE("Red & Purple"),
    RED_BLUE("Red & Blue"),
    NEON_BLUE("Neon Blue"),
    NEON_PURPLE("Neon Purple"),
    DUAL_CYBER("Dual Cyber")
}

enum class TargetSelectionMode(val label: String) {
    CLOSEST_CROSSHAIR("Crosshair"),
    LOWEST_HP("Lowest HP"),
    NEAREST_DISTANCE("Nearest")
}

enum class DodgeDirectionMode(val label: String) {
    SMART_AUTO("Smart Auto"),
    PERPENDICULAR("90° Strafe"),
    STRAFE_LEFT("Left"),
    STRAFE_RIGHT("Right"),
    BACKSTEP("Backstep")
}

data class AsxarState(
    val legitModeEnabled: Boolean = true,
    val safeTouchZonesEnabled: Boolean = true,
    val readOnlyTelemetryOnly: Boolean = true,
    val overlayRunning: Boolean = false,
    val autoLaunchOverlayWithGame: Boolean = true,
    val overlayAlpha: Float = 0.86f,
    val overlayStartCollapsed: Boolean = false,
    val showFpsInOverlay: Boolean = true,
    val showRamInOverlay: Boolean = true,
    val showBatteryInOverlay: Boolean = true,
    val accentTheme: AccentTheme = AccentTheme.RED_PURPLE,
    val neonGlowIntensity: Float = 0.85f,
    val cornerRadiusDp: Int = 16,
    val compactTextScale: Float = 1.0f,
    val autoCollapseSeconds: Int = 0,
    val touchPassthroughLocked: Boolean = false,
    val fps120ModeEnabled: Boolean = false,
    val force120FpsEnabled: Boolean = false,
    val experimental60HzMode: Boolean = false,
    val performanceModeEnabled: Boolean = false,
    val gameModeEnabled: Boolean = false,
    val triggerBotSimEnabled: Boolean = false,
    val triggerBotAutoShootEnabled: Boolean = true,
    val triggerBotSensitivity: Float = 0.65f,
    val triggerBotReactionDelayMs: Int = 90,
    val tcAutoAimEnabled: Boolean = true,
    val tcAimRadiusPx: Int = 220,
    val tcAimSpeed: Float = 0.72f,
    val tcAimFovDeg: Int = 95,
    val tcAimSmoothness: Float = 0.45f,
    val tcTargetSelection: TargetSelectionMode = TargetSelectionMode.CLOSEST_CROSSHAIR,
    val tcTriggerBotEnabled: Boolean = true,
    val tcTriggerDelayMs: Int = 65,
    val tcTriggerSensitivity: Float = 0.70f,
    val tcAutoDodgeEnabled: Boolean = true,
    val tcDodgeDirection: DodgeDirectionMode = DodgeDirectionMode.SMART_AUTO,
    val tcDodgeReactionMs: Int = 110,
    val tcEspEnabled: Boolean = true,
    val tcEspShowDistance: Boolean = true,
    val tcEspShowHealth: Boolean = true,
    val tcEspShowBoxes: Boolean = true,
    val tcCurveShotEnabled: Boolean = false,
    val tcActivePresetName: String = "Balanced Arena",
    val modMenu: ModMenuConfig = ModMenuConfig(),
    val screenDetectionRunning: Boolean = false,
    val enemyDetectionEnabled: Boolean = true,
    val enemyHighlightEnabled: Boolean = false,
    val detectionAlertEnabled: Boolean = false,
    val visionSensitivity: Float = 0.65f,
    val visionScanIntervalMs: Int = 160,
    val screenDetectionsTotal: Int = 0,
    val lastDetectedEnemyCount: Int = 0,
    val lastVisionProcessMs: Int = 0,
    val lastVisionStatus: String = "Standby",
    val gameLaunchCount: Int = 0,
    val screensAnalyzedCount: Int = 0,
    val aimDrillsCompleted: Int = 0,
    val bestAimReactionMs: Int = 0,
    val bestAimAccuracy: Int = 0,
    val loggedWins: Int = 0,
    val loggedLosses: Int = 0,
    val trophyDelta: Int = 0,
    val eventLogs: List<String> = emptyList()
)

class AppPreferences private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(loadFromPrefs())
    val state: StateFlow<AsxarState> = _state.asStateFlow()

    private fun loadFromPrefs(): AsxarState {
        val themeName = prefs.getString(KEY_ACCENT_THEME, AccentTheme.RED_PURPLE.name)
        val theme = runCatching { AccentTheme.valueOf(themeName ?: "") }
            .getOrDefault(AccentTheme.RED_PURPLE)

        val targetModeName = prefs.getString(KEY_TC_TARGET_MODE, TargetSelectionMode.CLOSEST_CROSSHAIR.name)
        val targetMode = runCatching { TargetSelectionMode.valueOf(targetModeName ?: "") }
            .getOrDefault(TargetSelectionMode.CLOSEST_CROSSHAIR)

        val dodgeModeName = prefs.getString(KEY_TC_DODGE_DIR, DodgeDirectionMode.SMART_AUTO.name)
        val dodgeMode = runCatching { DodgeDirectionMode.valueOf(dodgeModeName ?: "") }
            .getOrDefault(DodgeDirectionMode.SMART_AUTO)

        val savedLogs = prefs.getString(KEY_EVENT_LOGS, "")
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

        return AsxarState(
            legitModeEnabled = prefs.getBoolean(KEY_LEGIT_MODE, true),
            safeTouchZonesEnabled = prefs.getBoolean(KEY_SAFE_ZONES, true),
            readOnlyTelemetryOnly = prefs.getBoolean(KEY_READ_ONLY, true),
            overlayRunning = prefs.getBoolean(KEY_OVERLAY_RUNNING, false),
            autoLaunchOverlayWithGame = prefs.getBoolean(KEY_AUTO_OVERLAY, true),
            overlayAlpha = prefs.getFloat(KEY_OVERLAY_ALPHA, 0.86f).coerceIn(0.35f, 0.96f),
            overlayStartCollapsed = prefs.getBoolean(KEY_START_COLLAPSED, false),
            showFpsInOverlay = prefs.getBoolean(KEY_SHOW_FPS, true),
            showRamInOverlay = prefs.getBoolean(KEY_SHOW_RAM, true),
            showBatteryInOverlay = prefs.getBoolean(KEY_SHOW_BATTERY, true),
            accentTheme = theme,
            neonGlowIntensity = prefs.getFloat(KEY_GLOW_INTENSITY, 0.85f),
            cornerRadiusDp = prefs.getInt(KEY_CORNER_RADIUS, 16),
            compactTextScale = prefs.getFloat(KEY_TEXT_SCALE, 1.0f),
            autoCollapseSeconds = prefs.getInt(KEY_AUTO_COLLAPSE, 0),
            touchPassthroughLocked = prefs.getBoolean(KEY_TOUCH_LOCKED, false),
            fps120ModeEnabled = prefs.getBoolean(KEY_FPS_120_MODE, false),
            force120FpsEnabled = prefs.getBoolean(KEY_FORCE_120_FPS, false),
            experimental60HzMode = prefs.getBoolean(KEY_EXP_60HZ_MODE, false),
            performanceModeEnabled = prefs.getBoolean(KEY_PERFORMANCE_MODE, false),
            gameModeEnabled = prefs.getBoolean(KEY_GAME_MODE, false),
            triggerBotSimEnabled = prefs.getBoolean(KEY_TRIGGER_SIM_ENABLED, false),
            triggerBotAutoShootEnabled = prefs.getBoolean(KEY_TRIGGER_AUTO_SHOOT, true),
            triggerBotSensitivity = prefs.getFloat(KEY_TRIGGER_SIM_SENS, 0.65f).coerceIn(0.2f, 1.0f),
            triggerBotReactionDelayMs = prefs.getInt(KEY_TRIGGER_REACTION_DELAY, 90).coerceIn(0, 400),
            tcAutoAimEnabled = prefs.getBoolean(KEY_TC_AUTO_AIM, true),
            tcAimRadiusPx = prefs.getInt(KEY_TC_AIM_RADIUS, 220).coerceIn(80, 340),
            tcAimSpeed = prefs.getFloat(KEY_TC_AIM_SPEED, 0.72f).coerceIn(0.15f, 1.0f),
            tcAimFovDeg = prefs.getInt(KEY_TC_AIM_FOV, 95).coerceIn(30, 180),
            tcAimSmoothness = prefs.getFloat(KEY_TC_AIM_SMOOTH, 0.45f).coerceIn(0.05f, 0.95f),
            tcTargetSelection = targetMode,
            tcTriggerBotEnabled = prefs.getBoolean(KEY_TC_TRIGGER_BOT, true),
            tcTriggerDelayMs = prefs.getInt(KEY_TC_TRIGGER_DELAY, 65).coerceIn(0, 350),
            tcTriggerSensitivity = prefs.getFloat(KEY_TC_TRIGGER_SENS, 0.70f).coerceIn(0.2f, 1.0f),
            tcAutoDodgeEnabled = prefs.getBoolean(KEY_TC_AUTO_DODGE, true),
            tcDodgeDirection = dodgeMode,
            tcDodgeReactionMs = prefs.getInt(KEY_TC_DODGE_REACTION, 110).coerceIn(40, 350),
            tcEspEnabled = prefs.getBoolean(KEY_TC_ESP, true),
            tcEspShowDistance = prefs.getBoolean(KEY_TC_ESP_DIST, true),
            tcEspShowHealth = prefs.getBoolean(KEY_TC_ESP_HP, true),
            tcEspShowBoxes = prefs.getBoolean(KEY_TC_ESP_BOXES, true),
            tcCurveShotEnabled = prefs.getBoolean(KEY_TC_CURVE_SHOT, false),
            tcActivePresetName = prefs.getString(KEY_TC_ACTIVE_PRESET, "Balanced Arena") ?: "Balanced Arena",
            modMenu = ModMenuConfig.deserialize(prefs.getString(KEY_MOD_MENU, null)),
            screenDetectionRunning = false,
            enemyDetectionEnabled = prefs.getBoolean(KEY_ENEMY_DETECTION, true),
            enemyHighlightEnabled = prefs.getBoolean(KEY_ENEMY_HIGHLIGHT, false),
            detectionAlertEnabled = prefs.getBoolean(KEY_DETECTION_ALERT, false),
            visionSensitivity = prefs.getFloat(KEY_VISION_SENSITIVITY, 0.65f).coerceIn(0.2f, 1.0f),
            visionScanIntervalMs = prefs.getInt(KEY_VISION_INTERVAL_MS, 160).coerceIn(100, 350),
            screenDetectionsTotal = prefs.getInt(KEY_SCREEN_DETECTIONS_TOTAL, 0),
            gameLaunchCount = prefs.getInt(KEY_LAUNCH_COUNT, 0),
            screensAnalyzedCount = prefs.getInt(KEY_SCANS_COUNT, 0),
            aimDrillsCompleted = prefs.getInt(KEY_AIM_DRILLS, 0),
            bestAimReactionMs = prefs.getInt(KEY_BEST_REACTION, 0),
            bestAimAccuracy = prefs.getInt(KEY_BEST_ACCURACY, 0),
            loggedWins = prefs.getInt(KEY_WINS, 0),
            loggedLosses = prefs.getInt(KEY_LOSSES, 0),
            trophyDelta = prefs.getInt(KEY_TROPHY_DELTA, 0),
            eventLogs = savedLogs
        )
    }

    fun update(transform: (AsxarState) -> AsxarState) {
        val next = transform(_state.value)
        _state.value = next
        saveToPrefs(next)
    }

    fun updateModMenu(transform: (ModMenuConfig) -> ModMenuConfig) {
        update { current ->
            val nextMenu = transform(current.modMenu)
            current.copy(
                modMenu = nextMenu,
                tcAutoAimEnabled = nextMenu.aimAssist || nextMenu.aimBot,
                tcTriggerBotEnabled = nextMenu.triggerBot,
                tcAutoDodgeEnabled = nextMenu.autoDodge,
                tcEspEnabled = nextMenu.esp,
                tcCurveShotEnabled = nextMenu.naniControl,
                force120FpsEnabled = nextMenu.unlockFps,
                fps120ModeEnabled = nextMenu.unlockFps
            )
        }
    }

    fun appendLog(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val entry = "[$time] $message"
        update { current ->
            val merged = (listOf(entry) + current.eventLogs).take(30)
            current.copy(eventLogs = merged)
        }
    }

    fun saveTrainingPreset(slot: Int, customName: String? = null) {
        val s = _state.value
        val presetName = customName?.takeIf { it.isNotBlank() }?.replace("|", "") ?: when (slot) {
            1 -> "Slot 1 · Legit"
            2 -> "Slot 2 · Arena"
            else -> "Slot 3 · Reflex"
        }
        val payload = listOf(
            presetName,
            s.tcAutoAimEnabled,
            s.tcAimRadiusPx,
            s.tcAimSpeed,
            s.tcAimFovDeg,
            s.tcAimSmoothness,
            s.tcTargetSelection.name,
            s.tcTriggerBotEnabled,
            s.tcTriggerDelayMs,
            s.tcTriggerSensitivity,
            s.tcAutoDodgeEnabled,
            s.tcDodgeDirection.name,
            s.tcDodgeReactionMs,
            s.tcEspEnabled,
            s.tcEspShowDistance,
            s.tcEspShowHealth,
            s.tcEspShowBoxes,
            s.modMenu.serialize().replace("|", "")
        ).joinToString("|")
        prefs.edit().putString("$KEY_TC_PRESET_PREFIX$slot", payload).apply()
        update { it.copy(tcActivePresetName = presetName) }
        appendLog("Saved Mod Menu Config '$presetName' to slot $slot")
    }

    fun getPresetDisplayName(slot: Int): String {
        val raw = prefs.getString("$KEY_TC_PRESET_PREFIX$slot", null)
        if (!raw.isNullOrBlank()) {
            val parts = raw.split("|")
            if (parts.isNotEmpty() && parts[0].isNotBlank()) return parts[0]
        }
        return when (slot) {
            1 -> "Legit Practice"
            2 -> "Balanced Arena"
            else -> "Max Reflex"
        }
    }

    fun loadTrainingPreset(slot: Int) {
        val raw = prefs.getString("$KEY_TC_PRESET_PREFIX$slot", null)
        if (raw.isNullOrBlank()) {
            when (slot) {
                1 -> update {
                    it.copy(
                        tcAutoAimEnabled = true,
                        tcAimRadiusPx = 175,
                        tcAimSpeed = 0.42f,
                        tcAimFovDeg = 65,
                        tcAimSmoothness = 0.72f,
                        tcTargetSelection = TargetSelectionMode.CLOSEST_CROSSHAIR,
                        tcTriggerBotEnabled = true,
                        tcTriggerDelayMs = 120,
                        tcTriggerSensitivity = 0.55f,
                        tcAutoDodgeEnabled = true,
                        tcDodgeDirection = DodgeDirectionMode.PERPENDICULAR,
                        tcDodgeReactionMs = 150,
                        tcEspEnabled = true,
                        tcEspShowDistance = true,
                        tcEspShowHealth = true,
                        tcEspShowBoxes = true,
                        tcActivePresetName = "Legit Practice",
                        modMenu = it.modMenu.copy(
                            aimBot = false,
                            aimAssist = true,
                            autoAttack = false,
                            triggerBot = true,
                            autoDodge = true,
                            killAura = false,
                            esp = true
                        )
                    )
                }
                2 -> update {
                    it.copy(
                        tcAutoAimEnabled = true,
                        tcAimRadiusPx = 220,
                        tcAimSpeed = 0.72f,
                        tcAimFovDeg = 95,
                        tcAimSmoothness = 0.45f,
                        tcTargetSelection = TargetSelectionMode.CLOSEST_CROSSHAIR,
                        tcTriggerBotEnabled = true,
                        tcTriggerDelayMs = 65,
                        tcTriggerSensitivity = 0.70f,
                        tcAutoDodgeEnabled = true,
                        tcDodgeDirection = DodgeDirectionMode.SMART_AUTO,
                        tcDodgeReactionMs = 110,
                        tcEspEnabled = true,
                        tcEspShowDistance = true,
                        tcEspShowHealth = true,
                        tcEspShowBoxes = true,
                        tcActivePresetName = "Balanced Arena",
                        modMenu = it.modMenu.copy(
                            aimBot = false,
                            aimAssist = true,
                            triggerBot = true,
                            autoDodge = true,
                            esp = true
                        )
                    )
                }
                else -> update {
                    it.copy(
                        tcAutoAimEnabled = true,
                        tcAimRadiusPx = 310,
                        tcAimSpeed = 0.98f,
                        tcAimFovDeg = 165,
                        tcAimSmoothness = 0.14f,
                        tcTargetSelection = TargetSelectionMode.LOWEST_HP,
                        tcTriggerBotEnabled = true,
                        tcTriggerDelayMs = 20,
                        tcTriggerSensitivity = 0.90f,
                        tcAutoDodgeEnabled = true,
                        tcDodgeDirection = DodgeDirectionMode.SMART_AUTO,
                        tcDodgeReactionMs = 55,
                        tcEspEnabled = true,
                        tcEspShowDistance = true,
                        tcEspShowHealth = true,
                        tcEspShowBoxes = true,
                        tcActivePresetName = "Max Reflex",
                        modMenu = it.modMenu.copy(
                            aimBot = true,
                            aimAssist = true,
                            autoAttack = true,
                            triggerBot = true,
                            autoDodge = true,
                            killAura = true,
                            autoSuper = true,
                            esp = true,
                            tracers = true
                        )
                    )
                }
            }
            appendLog("Loaded built-in preset slot $slot")
            return
        }

        val p = raw.split("|")
        if (p.size >= 17) {
            update { current ->
                val restoredMenu = if (p.size >= 18 && p[17].isNotBlank()) {
                    ModMenuConfig.deserialize(p[17])
                } else {
                    current.modMenu
                }
                val autoAim = p[1].toBooleanStrictOrNull() ?: current.tcAutoAimEnabled
                val trig = p[7].toBooleanStrictOrNull() ?: current.tcTriggerBotEnabled
                val dodge = p[10].toBooleanStrictOrNull() ?: current.tcAutoDodgeEnabled
                val espOn = p[13].toBooleanStrictOrNull() ?: current.tcEspEnabled
                val syncedMenu = if (p.size >= 18 && p[17].isNotBlank()) {
                    restoredMenu
                } else {
                    restoredMenu.copy(
                        aimAssist = autoAim,
                        triggerBot = trig,
                        autoDodge = dodge,
                        esp = espOn
                    )
                }
                current.copy(
                    tcActivePresetName = p[0],
                    tcAutoAimEnabled = syncedMenu.aimBot || syncedMenu.aimAssist,
                    tcAimRadiusPx = p[2].toIntOrNull()?.coerceIn(80, 340) ?: current.tcAimRadiusPx,
                    tcAimSpeed = p[3].toFloatOrNull()?.coerceIn(0.15f, 1.0f) ?: current.tcAimSpeed,
                    tcAimFovDeg = p[4].toIntOrNull()?.coerceIn(30, 180) ?: current.tcAimFovDeg,
                    tcAimSmoothness = p[5].toFloatOrNull()?.coerceIn(0.05f, 0.95f) ?: current.tcAimSmoothness,
                    tcTargetSelection = runCatching { TargetSelectionMode.valueOf(p[6]) }.getOrDefault(current.tcTargetSelection),
                    tcTriggerBotEnabled = syncedMenu.triggerBot,
                    tcTriggerDelayMs = p[8].toIntOrNull()?.coerceIn(0, 350) ?: current.tcTriggerDelayMs,
                    tcTriggerSensitivity = p[9].toFloatOrNull()?.coerceIn(0.2f, 1.0f) ?: current.tcTriggerSensitivity,
                    tcAutoDodgeEnabled = syncedMenu.autoDodge,
                    tcDodgeDirection = runCatching { DodgeDirectionMode.valueOf(p[11]) }.getOrDefault(current.tcDodgeDirection),
                    tcDodgeReactionMs = p[12].toIntOrNull()?.coerceIn(40, 350) ?: current.tcDodgeReactionMs,
                    tcEspEnabled = syncedMenu.esp,
                    tcEspShowDistance = p[14].toBooleanStrictOrNull() ?: current.tcEspShowDistance,
                    tcEspShowHealth = p[15].toBooleanStrictOrNull() ?: current.tcEspShowHealth,
                    tcEspShowBoxes = p[16].toBooleanStrictOrNull() ?: current.tcEspShowBoxes,
                    tcCurveShotEnabled = syncedMenu.naniControl,
                    force120FpsEnabled = syncedMenu.unlockFps,
                    fps120ModeEnabled = syncedMenu.unlockFps,
                    modMenu = syncedMenu
                )
            }
            appendLog("Loaded Mod Menu Config '${p[0]}'")
        }
    }

    fun resetTrainingDefaults() {
        update {
            it.copy(
                tcAutoAimEnabled = true,
                tcAimRadiusPx = 220,
                tcAimSpeed = 0.72f,
                tcAimFovDeg = 95,
                tcAimSmoothness = 0.45f,
                tcTargetSelection = TargetSelectionMode.CLOSEST_CROSSHAIR,
                tcTriggerBotEnabled = true,
                tcTriggerDelayMs = 65,
                tcTriggerSensitivity = 0.70f,
                tcAutoDodgeEnabled = true,
                tcDodgeDirection = DodgeDirectionMode.SMART_AUTO,
                tcDodgeReactionMs = 110,
                tcEspEnabled = true,
                tcEspShowDistance = true,
                tcEspShowHealth = true,
                tcEspShowBoxes = true,
                tcCurveShotEnabled = false,
                tcActivePresetName = "Balanced Arena",
                modMenu = ModMenuConfig()
            )
        }
        appendLog("Mod Menu & Training Arena reset to Balanced Arena defaults")
    }

    fun recordAimDrill(reactionMs: Int, accuracyPct: Int) {
        update { current ->
            val nextBestReaction = when {
                reactionMs <= 0 -> current.bestAimReactionMs
                current.bestAimReactionMs == 0 -> reactionMs
                else -> minOf(current.bestAimReactionMs, reactionMs)
            }
            val nextBestAccuracy = maxOf(current.bestAimAccuracy, accuracyPct)
            current.copy(
                aimDrillsCompleted = current.aimDrillsCompleted + 1,
                bestAimReactionMs = nextBestReaction,
                bestAimAccuracy = nextBestAccuracy
            )
        }
        appendLog("Aim drill completed: ${accuracyPct}% accuracy, ${reactionMs}ms avg")
    }

    fun recordMatchOutcome(win: Boolean, trophies: Int) {
        update { current ->
            current.copy(
                loggedWins = if (win) current.loggedWins + 1 else current.loggedWins,
                loggedLosses = if (!win) current.loggedLosses + 1 else current.loggedLosses,
                trophyDelta = current.trophyDelta + trophies
            )
        }
        appendLog(if (win) "Logged match win (+$trophies trophies)" else "Logged match loss ($trophies trophies)")
    }

    fun resetAll() {
        prefs.edit().clear().apply()
        _state.value = AsxarState()
        appendLog("Preferences reset to factory defaults")
    }

    private fun saveToPrefs(s: AsxarState) {
        prefs.edit()
            .putBoolean(KEY_LEGIT_MODE, s.legitModeEnabled)
            .putBoolean(KEY_SAFE_ZONES, s.safeTouchZonesEnabled)
            .putBoolean(KEY_READ_ONLY, s.readOnlyTelemetryOnly)
            .putBoolean(KEY_OVERLAY_RUNNING, s.overlayRunning)
            .putBoolean(KEY_AUTO_OVERLAY, s.autoLaunchOverlayWithGame)
            .putFloat(KEY_OVERLAY_ALPHA, s.overlayAlpha)
            .putBoolean(KEY_START_COLLAPSED, s.overlayStartCollapsed)
            .putBoolean(KEY_SHOW_FPS, s.showFpsInOverlay)
            .putBoolean(KEY_SHOW_RAM, s.showRamInOverlay)
            .putBoolean(KEY_SHOW_BATTERY, s.showBatteryInOverlay)
            .putString(KEY_ACCENT_THEME, s.accentTheme.name)
            .putFloat(KEY_GLOW_INTENSITY, s.neonGlowIntensity)
            .putInt(KEY_CORNER_RADIUS, s.cornerRadiusDp)
            .putFloat(KEY_TEXT_SCALE, s.compactTextScale)
            .putInt(KEY_AUTO_COLLAPSE, s.autoCollapseSeconds)
            .putBoolean(KEY_TOUCH_LOCKED, s.touchPassthroughLocked)
            .putBoolean(KEY_FPS_120_MODE, s.fps120ModeEnabled)
            .putBoolean(KEY_FORCE_120_FPS, s.force120FpsEnabled)
            .putBoolean(KEY_EXP_60HZ_MODE, s.experimental60HzMode)
            .putBoolean(KEY_PERFORMANCE_MODE, s.performanceModeEnabled)
            .putBoolean(KEY_GAME_MODE, s.gameModeEnabled)
            .putBoolean(KEY_TRIGGER_SIM_ENABLED, s.triggerBotSimEnabled)
            .putBoolean(KEY_TRIGGER_AUTO_SHOOT, s.triggerBotAutoShootEnabled)
            .putFloat(KEY_TRIGGER_SIM_SENS, s.triggerBotSensitivity)
            .putInt(KEY_TRIGGER_REACTION_DELAY, s.triggerBotReactionDelayMs)
            .putBoolean(KEY_TC_AUTO_AIM, s.tcAutoAimEnabled)
            .putInt(KEY_TC_AIM_RADIUS, s.tcAimRadiusPx)
            .putFloat(KEY_TC_AIM_SPEED, s.tcAimSpeed)
            .putInt(KEY_TC_AIM_FOV, s.tcAimFovDeg)
            .putFloat(KEY_TC_AIM_SMOOTH, s.tcAimSmoothness)
            .putString(KEY_TC_TARGET_MODE, s.tcTargetSelection.name)
            .putBoolean(KEY_TC_TRIGGER_BOT, s.tcTriggerBotEnabled)
            .putInt(KEY_TC_TRIGGER_DELAY, s.tcTriggerDelayMs)
            .putFloat(KEY_TC_TRIGGER_SENS, s.tcTriggerSensitivity)
            .putBoolean(KEY_TC_AUTO_DODGE, s.tcAutoDodgeEnabled)
            .putString(KEY_TC_DODGE_DIR, s.tcDodgeDirection.name)
            .putInt(KEY_TC_DODGE_REACTION, s.tcDodgeReactionMs)
            .putBoolean(KEY_TC_ESP, s.tcEspEnabled)
            .putBoolean(KEY_TC_ESP_DIST, s.tcEspShowDistance)
            .putBoolean(KEY_TC_ESP_HP, s.tcEspShowHealth)
            .putBoolean(KEY_TC_ESP_BOXES, s.tcEspShowBoxes)
            .putBoolean(KEY_TC_CURVE_SHOT, s.tcCurveShotEnabled)
            .putString(KEY_TC_ACTIVE_PRESET, s.tcActivePresetName)
            .putString(KEY_MOD_MENU, s.modMenu.serialize())
            .putBoolean(KEY_ENEMY_DETECTION, s.enemyDetectionEnabled)
            .putBoolean(KEY_ENEMY_HIGHLIGHT, s.enemyHighlightEnabled)
            .putBoolean(KEY_DETECTION_ALERT, s.detectionAlertEnabled)
            .putFloat(KEY_VISION_SENSITIVITY, s.visionSensitivity)
            .putInt(KEY_VISION_INTERVAL_MS, s.visionScanIntervalMs)
            .putInt(KEY_SCREEN_DETECTIONS_TOTAL, s.screenDetectionsTotal)
            .putInt(KEY_LAUNCH_COUNT, s.gameLaunchCount)
            .putInt(KEY_SCANS_COUNT, s.screensAnalyzedCount)
            .putInt(KEY_AIM_DRILLS, s.aimDrillsCompleted)
            .putInt(KEY_BEST_REACTION, s.bestAimReactionMs)
            .putInt(KEY_BEST_ACCURACY, s.bestAimAccuracy)
            .putInt(KEY_WINS, s.loggedWins)
            .putInt(KEY_LOSSES, s.loggedLosses)
            .putInt(KEY_TROPHY_DELTA, s.trophyDelta)
            .putString(KEY_EVENT_LOGS, s.eventLogs.joinToString("\n"))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "asxar_azam_prefs"
        private const val KEY_LEGIT_MODE = "legit_mode"
        private const val KEY_SAFE_ZONES = "safe_zones"
        private const val KEY_READ_ONLY = "read_only"
        private const val KEY_OVERLAY_RUNNING = "overlay_running"
        private const val KEY_AUTO_OVERLAY = "auto_overlay"
        private const val KEY_OVERLAY_ALPHA = "overlay_alpha"
        private const val KEY_START_COLLAPSED = "start_collapsed"
        private const val KEY_SHOW_FPS = "show_fps"
        private const val KEY_SHOW_RAM = "show_ram"
        private const val KEY_SHOW_BATTERY = "show_battery"
        private const val KEY_ACCENT_THEME = "accent_theme"
        private const val KEY_GLOW_INTENSITY = "glow_intensity"
        private const val KEY_CORNER_RADIUS = "corner_radius"
        private const val KEY_TEXT_SCALE = "text_scale"
        private const val KEY_AUTO_COLLAPSE = "auto_collapse"
        private const val KEY_TOUCH_LOCKED = "touch_locked"
        private const val KEY_FPS_120_MODE = "fps_120_mode"
        private const val KEY_FORCE_120_FPS = "force_120_fps"
        private const val KEY_EXP_60HZ_MODE = "exp_60hz_mode"
        private const val KEY_PERFORMANCE_MODE = "performance_mode"
        private const val KEY_GAME_MODE = "game_mode"
        private const val KEY_TRIGGER_SIM_ENABLED = "trigger_sim_enabled"
        private const val KEY_TRIGGER_AUTO_SHOOT = "trigger_auto_shoot"
        private const val KEY_TRIGGER_SIM_SENS = "trigger_sim_sens"
        private const val KEY_TRIGGER_REACTION_DELAY = "trigger_reaction_delay"
        private const val KEY_TC_AUTO_AIM = "tc_auto_aim"
        private const val KEY_TC_AIM_RADIUS = "tc_aim_radius"
        private const val KEY_TC_AIM_SPEED = "tc_aim_speed"
        private const val KEY_TC_AIM_FOV = "tc_aim_fov"
        private const val KEY_TC_AIM_SMOOTH = "tc_aim_smooth"
        private const val KEY_TC_TARGET_MODE = "tc_target_mode"
        private const val KEY_TC_TRIGGER_BOT = "tc_trigger_bot"
        private const val KEY_TC_TRIGGER_DELAY = "tc_trigger_delay"
        private const val KEY_TC_TRIGGER_SENS = "tc_trigger_sens"
        private const val KEY_TC_AUTO_DODGE = "tc_auto_dodge"
        private const val KEY_TC_DODGE_DIR = "tc_dodge_dir"
        private const val KEY_TC_DODGE_REACTION = "tc_dodge_reaction"
        private const val KEY_TC_ESP = "tc_esp"
        private const val KEY_TC_ESP_DIST = "tc_esp_dist"
        private const val KEY_TC_ESP_HP = "tc_esp_hp"
        private const val KEY_TC_ESP_BOXES = "tc_esp_boxes"
        private const val KEY_TC_CURVE_SHOT = "tc_curve_shot"
        private const val KEY_TC_ACTIVE_PRESET = "tc_active_preset"
        private const val KEY_TC_PRESET_PREFIX = "tc_preset_slot_"
        private const val KEY_MOD_MENU = "mod_menu_config_v1"
        private const val KEY_ENEMY_DETECTION = "enemy_detection"
        private const val KEY_ENEMY_HIGHLIGHT = "enemy_highlight"
        private const val KEY_DETECTION_ALERT = "detection_alert"
        private const val KEY_VISION_SENSITIVITY = "vision_sensitivity"
        private const val KEY_VISION_INTERVAL_MS = "vision_interval_ms"
        private const val KEY_SCREEN_DETECTIONS_TOTAL = "screen_detections_total"
        private const val KEY_LAUNCH_COUNT = "launch_count"
        private const val KEY_SCANS_COUNT = "scans_count"
        private const val KEY_AIM_DRILLS = "aim_drills"
        private const val KEY_BEST_REACTION = "best_reaction"
        private const val KEY_BEST_ACCURACY = "best_accuracy"
        private const val KEY_WINS = "wins"
        private const val KEY_LOSSES = "losses"
        private const val KEY_TROPHY_DELTA = "trophy_delta"
        private const val KEY_EVENT_LOGS = "event_logs"

        @Volatile
        private var instance: AppPreferences? = null

        fun getInstance(context: Context): AppPreferences {
            return instance ?: synchronized(this) {
                instance ?: AppPreferences(context).also { instance = it }
            }
        }
    }
}
