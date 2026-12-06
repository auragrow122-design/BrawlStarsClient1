package com.asxar.azam.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.asxar.azam.AsxarApplication
import com.asxar.azam.MainActivity
import com.asxar.azam.R
import com.asxar.azam.data.AccentTheme
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.ArenaWorldTheme
import com.asxar.azam.data.AsxarState
import com.asxar.azam.data.PlayerSkinStyle
import com.asxar.azam.telemetry.DeviceTelemetry
import com.asxar.azam.telemetry.LiveFpsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class HudModCategory(val label: String) {
    COMBAT("Combat"),
    VISUALS("Visuals"),
    CUSTOM("Custom"),
    MISC("Misc")
}

class FloatingPanelService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: AppPreferences
    private var rootContainer: LinearLayout? = null
    private var collapsedOrb: TextView? = null
    private var expandedCard: LinearLayout? = null
    private var telemetryLine: TextView? = null
    private var safeZoneBadge: TextView? = null
    private var modulesContainer: LinearLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val tabButtons = LinkedHashMap<HudModCategory, TextView>()
    private var activeCategory = HudModCategory.COMBAT

    private var isExpanded = true
    private var latestFps = 60
    private var fpsTracker: LiveFpsTracker? = null
    private var autoCollapseJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = AppPreferences.getInstance(this)

        if (!Settings.canDrawOverlays(this)) {
            prefs.update { it.copy(overlayRunning = false) }
            stopSelf()
            return
        }

        promoteToForeground()
        buildOverlayView()
        startTelemetryLoops()
        observePreferences()

        prefs.update { it.copy(overlayRunning = true) }
        prefs.appendLog("Floating Mod Menu HUD started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        fpsTracker?.stop()
        autoCollapseJob?.cancel()
        serviceScope.cancel()
        rootContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        rootContainer = null
        prefs.update { it.copy(overlayRunning = false) }
        prefs.appendLog("Floating Mod Menu HUD stopped")
        super.onDestroy()
    }

    private fun promoteToForeground() {
        val launchAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            101,
            launchAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingPanelService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(
            this,
            AsxarApplication.OVERLAY_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_asxar_launcher)
            .setContentTitle(getString(R.string.overlay_notif_title))
            .setContentText(getString(R.string.overlay_notif_text))
            .setContentIntent(pendingOpen)
            .addAction(0, "Close", pendingStop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayView() {
        val state = prefs.state.value
        isExpanded = !state.overlayStartCollapsed

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(38)
        }
        layoutParams = params

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        rootContainer = root

        // Collapsed Floating Mod Menu Orb
        val orb = TextView(this).apply {
            text = "BS"
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF2E4C"))
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(11), dp(13), dp(11))
            visibility = if (isExpanded) View.GONE else View.VISIBLE
            setOnClickListener { toggleExpanded(true) }
        }
        collapsedOrb = orb

        // Expanded Floating Mod Menu Card
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = if (isExpanded) View.VISIBLE else View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(262), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        expandedCard = card

        // Header Row (drag handle + collapse button)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(3))
        }

        val titleView = TextView(this).apply {
            text = "BRAWL STARS MOD MENU"
            textSize = 11.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val collapseBtn = TextView(this).apply {
            text = "—"
            textSize = 15f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { toggleExpanded(false) }
        }

        headerRow.addView(titleView)
        headerRow.addView(collapseBtn)

        // Live Real Telemetry Strip
        val telemetry = TextView(this).apply {
            text = "60fps/60Hz · --MB · --°C"
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            setTextColor(Color.parseColor("#C084FC"))
            setPadding(0, dp(1), 0, dp(2))
        }
        telemetryLine = telemetry

        val safeBadge = TextView(this).apply {
            text = "Real HUD/120Hz · Combat/Visuals: Training Mode"
            textSize = 9f
            setTextColor(Color.parseColor("#34D399"))
            setPadding(0, 0, 0, dp(6))
        }
        safeZoneBadge = safeBadge

        // 4 Category Tabs Row
        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        tabButtons.clear()
        HudModCategory.entries.forEachIndexed { index, category ->
            val tabBtn = TextView(this).apply {
                text = category.label
                textSize = 10f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    activeCategory = category
                    renderCategoryModules(prefs.state.value)
                    updateTabVisuals()
                    scheduleAutoCollapse()
                }
            }
            tabButtons[category] = tabBtn
            tabsRow.addView(tabBtn)
            if (index < HudModCategory.entries.lastIndex) {
                tabsRow.addView(spacer(dp(4)))
            }
        }

        // Scrollable Module Switches Container
        val modulesScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(212)
            )
            isVerticalScrollBarEnabled = false
        }

        val modList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        modulesContainer = modList
        modulesScroll.addView(modList)

        // Bottom Action Row
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        val openTrainingBtn = buildChipButton("Arena", "#FF2E4C") {
            openAppRoute("panel/training_client")
        }
        val openAppBtn = buildChipButton("App", "#A855F7") {
            openAppRoute(null)
        }
        val closeBtn = buildChipButton("Exit", "#FB7185") {
            stopSelf()
        }

        actionsRow.addView(openTrainingBtn)
        actionsRow.addView(spacer(dp(6)))
        actionsRow.addView(openAppBtn)
        actionsRow.addView(spacer(dp(6)))
        actionsRow.addView(closeBtn)

        card.addView(headerRow)
        card.addView(telemetry)
        card.addView(safeBadge)
        card.addView(tabsRow)
        card.addView(modulesScroll)
        card.addView(actionsRow)

        root.addView(orb)
        root.addView(card)

        // Attach drag listener to Orb & Header Row
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var dragging = false

        val dragListener = View.OnTouchListener { _, event ->
            val currentParams = layoutParams ?: return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = currentParams.x
                    initialY = currentParams.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    dragging = false
                    false
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).roundToInt()
                    val dy = (event.rawY - touchStartY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val (clampedX, clampedY) = clampCoordinates(
                            initialX + dx,
                            initialY + dy,
                            root.width.coerceAtLeast(dp(48)),
                            root.height.coerceAtLeast(dp(48))
                        )
                        currentParams.x = clampedX
                        currentParams.y = clampedY
                        runCatching { windowManager.updateViewLayout(root, currentParams) }
                        true
                    } else {
                        false
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        snapToSafeEdge(root, currentParams)
                        dragging = false
                        true
                    } else {
                        false
                    }
                }

                else -> false
            }
        }

        orb.setOnTouchListener(dragListener)
        headerRow.setOnTouchListener(dragListener)

        applyStyling(state)
        windowManager.addView(root, params)
        scheduleAutoCollapse()
    }

    private fun renderCategoryModules(state: AsxarState) {
        val container = modulesContainer ?: return
        container.removeAllViews()
        val m = state.modMenu

        when (activeCategory) {
            HudModCategory.COMBAT -> {
                addToggle(container, "AimBot", m.aimBot, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(aimBot = !it.aimBot) }
                }
                addToggle(container, "Aim Assist", m.aimAssist, "#A855F7") {
                    prefs.updateModMenu { it.copy(aimAssist = !it.aimAssist) }
                }
                addToggle(container, "Auto Attack", m.autoAttack, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(autoAttack = !it.autoAttack) }
                }
                addToggle(container, "Trigger Bot", m.triggerBot, "#A855F7") {
                    prefs.updateModMenu { it.copy(triggerBot = !it.triggerBot) }
                }
                addToggle(container, "Auto Dodge", m.autoDodge, "#10B981") {
                    prefs.updateModMenu { it.copy(autoDodge = !it.autoDodge) }
                }
                addToggle(container, "Kill Aura", m.killAura, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(killAura = !it.killAura) }
                }
                addToggle(container, "Auto Super", m.autoSuper, "#F59E0B") {
                    prefs.updateModMenu { it.copy(autoSuper = !it.autoSuper) }
                }
                addToggle(container, "Auto Hypercharge", m.autoHypercharge, "#A855F7") {
                    prefs.updateModMenu { it.copy(autoHypercharge = !it.autoHypercharge) }
                }
                addToggle(container, "Mortis Chain", m.mortisChain, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(mortisChain = !it.mortisChain) }
                }
                addToggle(container, "Nani Control", m.naniControl, "#A855F7") {
                    prefs.updateModMenu { it.copy(naniControl = !it.naniControl) }
                }
                addToggle(container, "Auto Goal", m.autoGoal, "#10B981") {
                    prefs.updateModMenu { it.copy(autoGoal = !it.autoGoal) }
                }
                addToggle(container, "Auto Farm", m.autoFarm, "#F59E0B") {
                    prefs.updateModMenu { it.copy(autoFarm = !it.autoFarm) }
                }
            }

            HudModCategory.VISUALS -> {
                addToggle(container, "ESP", m.esp, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(esp = !it.esp) }
                }
                addToggle(container, "Chams", m.chams, "#A855F7") {
                    prefs.updateModMenu { it.copy(chams = !it.chams) }
                }
                addToggle(container, "Enemy Ammo", m.enemyAmmo, "#F59E0B") {
                    prefs.updateModMenu { it.copy(enemyAmmo = !it.enemyAmmo) }
                }
                addToggle(container, "Player Markers", m.playerMarkers, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(playerMarkers = !it.playerMarkers) }
                }
                addToggle(container, "Attack Range", m.attackRange, "#A855F7") {
                    prefs.updateModMenu { it.copy(attackRange = !it.attackRange) }
                }
                addToggle(container, "Tracers", m.tracers, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(tracers = !it.tracers) }
                }
                addToggle(container, "Trap Markers", m.trapMarkers, "#F59E0B") {
                    prefs.updateModMenu { it.copy(trapMarkers = !it.trapMarkers) }
                }
                addToggle(container, "Teammate HP", m.teammateHp, "#10B981") {
                    prefs.updateModMenu { it.copy(teammateHp = !it.teammateHp) }
                }
                addToggle(container, "Respawn Timer", m.respawnTimer, "#A855F7") {
                    prefs.updateModMenu { it.copy(respawnTimer = !it.respawnTimer) }
                }
                addToggle(container, "DPS Counter", m.dpsCounter, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(dpsCounter = !it.dpsCounter) }
                }
                addToggle(container, "Ball Trajectory", m.ballTrajectory, "#10B981") {
                    prefs.updateModMenu { it.copy(ballTrajectory = !it.ballTrajectory) }
                }
                addToggle(container, "Screen Boxes (Overlay)", state.enemyHighlightEnabled, "#FF2E4C") {
                    prefs.update { it.copy(enemyHighlightEnabled = !it.enemyHighlightEnabled) }
                }
            }

            HudModCategory.CUSTOM -> {
                addActionRow(container, "Skin Changer", m.skinStyle.label, "#A855F7") {
                    val values = PlayerSkinStyle.entries
                    val next = values[(m.skinStyle.ordinal + 1) % values.size]
                    prefs.updateModMenu { it.copy(skinStyle = next) }
                }
                addActionRow(container, "World Color", m.worldTheme.label, "#FF2E4C") {
                    val values = ArenaWorldTheme.entries
                    val next = values[(m.worldTheme.ordinal + 1) % values.size]
                    prefs.updateModMenu { it.copy(worldTheme = next) }
                }
                addToggle(container, "Custom HUD", m.customHud, "#A855F7") {
                    prefs.updateModMenu { it.copy(customHud = !it.customHud) }
                }
                addToggle(container, "Hit Sound", m.hitSound, "#10B981") {
                    prefs.updateModMenu { it.copy(hitSound = !it.hitSound) }
                }
                addActionRow(container, "Custom Nickname", m.customNickname, "#C084FC") {
                    openAppRoute("panel/training_client")
                }
                addToggle(container, "Background GIF", m.backgroundGif, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(backgroundGif = !it.backgroundGif) }
                }
                addActionRow(container, "Config System", state.tcActivePresetName, "#10B981") {
                    openAppRoute("panel/training_client")
                }
            }

            HudModCategory.MISC -> {
                addToggle(container, "FPS Counter", m.fpsCounter, "#10B981") {
                    prefs.updateModMenu { it.copy(fpsCounter = !it.fpsCounter) }
                    prefs.update { it.copy(showFpsInOverlay = !it.showFpsInOverlay) }
                }
                addToggle(container, "Unlock FPS (120Hz)", m.unlockFps, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(unlockFps = !it.unlockFps) }
                }
                addToggle(container, "Disable VSync", m.disableVSync, "#A855F7") {
                    prefs.updateModMenu { it.copy(disableVSync = !it.disableVSync) }
                }
                addToggle(container, "Wider Camera", m.widerCamera, "#38BDF8") {
                    prefs.updateModMenu {
                        val wider = !it.widerCamera
                        it.copy(widerCamera = wider, cameraZoom = if (wider) 0.76f else 1.0f)
                    }
                }
                addToggle(container, "Auto Spin", m.autoSpin, "#F59E0B") {
                    prefs.updateModMenu { it.copy(autoSpin = !it.autoSpin) }
                }
                addToggle(container, "Anti AFK", m.antiAfk, "#10B981") {
                    prefs.updateModMenu { it.copy(antiAfk = !it.antiAfk) }
                }
                addToggle(container, "Follow Ally", m.followAlly, "#A855F7") {
                    prefs.updateModMenu { it.copy(followAlly = !it.followAlly) }
                }
                addToggle(container, "Ping Display", m.pingDisplay, "#38BDF8") {
                    prefs.updateModMenu { it.copy(pingDisplay = !it.pingDisplay) }
                }
                addToggle(container, "Coordinates", m.coordinates, "#C084FC") {
                    prefs.updateModMenu { it.copy(coordinates = !it.coordinates) }
                }
                addToggle(container, "Hide HUD", m.hideHud, "#FF2E4C") {
                    prefs.updateModMenu { it.copy(hideHud = !it.hideHud) }
                    toggleExpanded(false)
                }
            }
        }
    }

    private fun addToggle(
        parent: LinearLayout,
        label: String,
        active: Boolean,
        hex: String,
        onClick: () -> Unit
    ) {
        val tv = TextView(this).apply {
            text = "$label  ·  ${if (active) "ON" else "OFF"}"
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#94A3B8"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (active) "#1C1429" else "#0F1320"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor(if (active) hex else "#1D283E"))
            }
            setOnClickListener {
                onClick()
                scheduleAutoCollapse()
            }
        }
        parent.addView(tv)
        parent.addView(verticalGap(dp(4)))
    }

    private fun addActionRow(
        parent: LinearLayout,
        label: String,
        valueText: String,
        hex: String,
        onClick: () -> Unit
    ) {
        val tv = TextView(this).apply {
            text = "$label: $valueText"
            textSize = 10.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#161124"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor(hex))
            }
            setOnClickListener {
                onClick()
                scheduleAutoCollapse()
            }
        }
        parent.addView(tv)
        parent.addView(verticalGap(dp(4)))
    }

    private fun updateTabVisuals() {
        tabButtons.forEach { (cat, btn) ->
            val selected = cat == activeCategory
            btn.setTextColor(Color.parseColor(if (selected) "#FFFFFF" else "#94A3B8"))
            btn.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#261229" else "#0C101C"))
                cornerRadius = dp(7).toFloat()
                setStroke(dp(1), Color.parseColor(if (selected) "#FF2E4C" else "#1D283E"))
            }
        }
    }

    private fun openAppRoute(route: String?) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (route != null) {
                putExtra("open_route", route)
            }
        }
        startActivity(openIntent)
        toggleExpanded(false)
    }

    private fun toggleExpanded(expand: Boolean) {
        if (isExpanded == expand) return
        isExpanded = expand
        val orb = collapsedOrb ?: return
        val card = expandedCard ?: return

        if (expand) {
            orb.visibility = View.GONE
            card.alpha = 0f
            card.scaleX = 0.88f
            card.scaleY = 0.88f
            card.visibility = View.VISIBLE
            card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180L)
                .setInterpolator(OvershootInterpolator(1.1f))
                .start()
            scheduleAutoCollapse()
        } else {
            card.animate()
                .alpha(0f)
                .scaleX(0.88f)
                .scaleY(0.88f)
                .setDuration(140L)
                .withEndAction {
                    card.visibility = View.GONE
                    orb.alpha = 0f
                    orb.visibility = View.VISIBLE
                    orb.animate().alpha(1f).setDuration(140L).start()
                }
                .start()
        }
    }

    private fun scheduleAutoCollapse() {
        autoCollapseJob?.cancel()
        val timeoutSec = prefs.state.value.autoCollapseSeconds
        if (timeoutSec > 0 && isExpanded) {
            autoCollapseJob = serviceScope.launch {
                delay(timeoutSec * 1000L)
                toggleExpanded(false)
            }
        }
    }

    private fun clampCoordinates(
        rawX: Int,
        rawY: Int,
        viewWidth: Int,
        viewHeight: Int
    ): Pair<Int, Int> {
        val metrics = resources.displayMetrics
        val maxX = (metrics.widthPixels - viewWidth - dp(6)).coerceAtLeast(0)
        val safeMaxY = if (prefs.state.value.safeTouchZonesEnabled && !isExpanded) {
            (metrics.heightPixels * 0.56f - viewHeight).roundToInt().coerceAtLeast(dp(20))
        } else {
            (metrics.heightPixels - viewHeight - dp(12)).coerceAtLeast(dp(20))
        }
        return rawX.coerceIn(dp(6), maxX) to rawY.coerceIn(dp(20), safeMaxY)
    }

    private fun snapToSafeEdge(view: View, params: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        val viewW = view.width.coerceAtLeast(dp(48))
        val targetX = if (params.x + viewW / 2 < metrics.widthPixels / 2) {
            dp(10)
        } else {
            (metrics.widthPixels - viewW - dp(10)).coerceAtLeast(dp(10))
        }

        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 190L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun observePreferences() {
        serviceScope.launch {
            prefs.state.collectLatest { state ->
                applyStyling(state)
                layoutParams?.let { params ->
                    rootContainer?.let { root ->
                        val (cx, cy) = clampCoordinates(
                            params.x,
                            params.y,
                            root.width.coerceAtLeast(dp(48)),
                            root.height.coerceAtLeast(dp(48))
                        )
                        params.x = cx
                        params.y = cy
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                }
            }
        }
    }

    private fun applyStyling(state: AsxarState) {
        val alphaInt = (state.overlayAlpha.coerceIn(0.35f, 0.96f) * 255).roundToInt()
        val bgColor = Color.argb(alphaInt, 8, 10, 18)
        val strokeHex = when (state.accentTheme) {
            AccentTheme.RED_PURPLE -> "#FF2E4C"
            AccentTheme.RED_BLUE -> "#FF2E4C"
            AccentTheme.NEON_BLUE -> "#00D2FF"
            AccentTheme.NEON_PURPLE -> "#A855F7"
            AccentTheme.DUAL_CYBER -> "#38BDF8"
        }

        val cardBg = GradientDrawable().apply {
            setColor(bgColor)
            cornerRadius = dp(state.cornerRadiusDp.coerceIn(8, 22)).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
        expandedCard?.background = cardBg

        val orbBg = GradientDrawable().apply {
            setColor(bgColor)
            shape = GradientDrawable.OVAL
            setStroke(dp(2), Color.parseColor(strokeHex))
        }
        collapsedOrb?.background = orbBg
        collapsedOrb?.setTextColor(Color.parseColor(strokeHex))

        updateTabVisuals()
        renderCategoryModules(state)
    }

    private fun startTelemetryLoops() {
        val tracker = LiveFpsTracker { fps ->
            latestFps = fps
        }
        fpsTracker = tracker
        tracker.start()

        serviceScope.launch {
            while (isActive) {
                val state = prefs.state.value
                val snap = DeviceTelemetry.readSnapshot(this@FloatingPanelService)
                val parts = mutableListOf<String>()
                if (state.showFpsInOverlay && state.modMenu.fpsCounter) parts += "${latestFps}fps/${snap.displayRefreshHz}Hz"
                if (state.showRamInOverlay) parts += "${snap.availRamMb}MB"
                if (state.showBatteryInOverlay) parts += "${snap.batteryTempC.roundToInt()}°C"
                telemetryLine?.text = if (parts.isEmpty()) "HUD Telemetry Hidden" else parts.joinToString(" · ")
                delay(1000L)
            }
        }
    }

    private fun buildChipButton(
        label: String,
        strokeColorHex: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181226"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor(strokeColorHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun spacer(widthPx: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(widthPx, 1)
        }
    }

    private fun verticalGap(heightPx: Int): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, heightPx)
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).roundToInt()
    }

    companion object {
        private const val NOTIF_ID = 4041
        private const val ACTION_STOP = "com.asxar.azam.overlay.STOP"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, FloatingPanelService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingPanelService::class.java))
        }
    }
}
