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
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.asxar.azam.AsxarApplication
import com.asxar.azam.MainActivity
import com.asxar.azam.R
import com.asxar.azam.data.AccentTheme
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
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

class FloatingPanelService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: AppPreferences
    private var rootContainer: LinearLayout? = null
    private var collapsedOrb: TextView? = null
    private var expandedCard: LinearLayout? = null
    private var telemetryLine: TextView? = null
    private var safeZoneBadge: TextView? = null
    private var hudToggleBtn: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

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
        prefs.appendLog("Floating overlay panel started")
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
        prefs.appendLog("Floating overlay panel stopped")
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
            x = dp(16)
            y = dp(48)
        }
        layoutParams = params

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        rootContainer = root

        // Collapsed Floating Orb (44dp neon pill)
        val orb = TextView(this).apply {
            text = "BS"
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#FF2E4C"))
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = if (isExpanded) View.GONE else View.VISIBLE
            setOnClickListener { toggleExpanded(true) }
        }
        collapsedOrb = orb

        // Expanded Transparent HUD Panel
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = if (isExpanded) View.VISIBLE else View.GONE
        }
        expandedCard = card

        // Header row (drag handle + collapse button)
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = "BRAWL STARS CLIENT"
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setTextColor(Color.parseColor("#F1F5F9"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val collapseBtn = TextView(this).apply {
            text = "—"
            textSize = 14f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { toggleExpanded(false) }
        }

        headerRow.addView(titleView)
        headerRow.addView(collapseBtn)

        // Live Telemetry Line (FPS / RAM / Battery)
        val telemetry = TextView(this).apply {
            text = "FPS 60 · RAM -- · BAT --%"
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            setTextColor(Color.parseColor("#7DD3FC"))
            setPadding(0, dp(6), 0, dp(6))
        }
        telemetryLine = telemetry

        // Safe-Zone Status Indicator
        val safeBadge = TextView(this).apply {
            text = "Safe Zone: ON (Controls Clear)"
            textSize = 10f
            setTextColor(Color.parseColor("#34D399"))
            setPadding(0, 0, 0, dp(8))
        }
        safeZoneBadge = safeBadge

        // Quick Action Row
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val toggleSafeBtn = buildChipButton("Safe", "#A855F7") {
            prefs.update { it.copy(safeTouchZonesEnabled = !it.safeTouchZonesEnabled) }
            scheduleAutoCollapse()
        }
        hudToggleBtn = toggleSafeBtn

        val openAppBtn = buildChipButton("App", "#C084FC") {
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(openIntent)
            toggleExpanded(false)
        }

        val closeBtn = buildChipButton("Exit", "#FB7185") {
            stopSelf()
        }

        actionsRow.addView(toggleSafeBtn)
        actionsRow.addView(spacer(dp(6)))
        actionsRow.addView(openAppBtn)
        actionsRow.addView(spacer(dp(6)))
        actionsRow.addView(closeBtn)

        card.addView(headerRow)
        card.addView(telemetry)
        card.addView(safeBadge)
        card.addView(actionsRow)

        root.addView(orb)
        root.addView(card)

        // Attach finger drag + edge snap listener to root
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

        root.setOnTouchListener(dragListener)
        orb.setOnTouchListener(dragListener)
        card.setOnTouchListener(dragListener)

        applyStyling(state)
        windowManager.addView(root, params)
        scheduleAutoCollapse()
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
        // Safe-Zone avoids bottom 42% of screen where Brawl Stars movement/super controls reside
        val safeMaxY = if (prefs.state.value.safeTouchZonesEnabled) {
            (metrics.heightPixels * 0.56f - viewHeight).roundToInt().coerceAtLeast(dp(24))
        } else {
            (metrics.heightPixels - viewHeight - dp(12)).coerceAtLeast(dp(24))
        }
        return rawX.coerceIn(dp(6), maxX) to rawY.coerceIn(dp(24), safeMaxY)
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
        val bgColor = Color.argb(alphaInt, 10, 14, 24)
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

        safeZoneBadge?.text = if (state.safeTouchZonesEnabled) {
            "Safe Zone: ON (Controls Clear)"
        } else {
            "Safe Zone: Free Placement"
        }
        safeZoneBadge?.setTextColor(
            Color.parseColor(if (state.safeTouchZonesEnabled) "#34D399" else "#F59E0B")
        )
        hudToggleBtn?.text = if (state.safeTouchZonesEnabled) "Safe:ON" else "Safe:OFF"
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
                if (state.showFpsInOverlay) parts += "${latestFps}fps/${snap.displayRefreshHz}Hz"
                if (state.showRamInOverlay) parts += "${snap.availRamMb}MB free"
                if (state.showBatteryInOverlay) {
                    parts += "${snap.batteryPercent}% (${snap.batteryTempC.roundToInt()}°C)"
                }
                telemetryLine?.text = if (parts.isEmpty()) {
                    "Telemetry hidden in settings"
                } else {
                    parts.joinToString(" · ")
                }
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
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#182238"))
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
