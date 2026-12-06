package com.asxar.azam.projection

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.asxar.azam.AsxarApplication
import com.asxar.azam.MainActivity
import com.asxar.azam.R
import com.asxar.azam.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ScreenDetectionService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var prefs: AppPreferences
    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var highlightOverlay: EnemyHighlightOverlay? = null

    @Volatile
    private var lastScanAtMs = 0L

    @Volatile
    private var lastAlertNotifAtMs = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                prefs.appendLog("Screen capture stopped by Android system")
                prefs.update {
                    it.copy(
                        screenDetectionRunning = false,
                        lastDetectedEnemyCount = 0,
                        lastVisionStatus = "Stopped by system"
                    )
                }
                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = AppPreferences.getInstance(this)
        highlightOverlay = EnemyHighlightOverlay(this)

        handlerThread = HandlerThread("AsxarVisionThread").apply { start() }
        bgHandler = Handler(handlerThread!!.looper)

        serviceScope.launch {
            prefs.state.collectLatest { state ->
                if (!state.enemyHighlightEnabled || !state.enemyDetectionEnabled) {
                    highlightOverlay?.hide()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        // Must promote foreground service with MEDIA_PROJECTION type BEFORE calling getMediaProjection
        promoteToForeground()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (intent == null) {
            null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            val err = "Screen capture permission was not granted."
            ScreenDetectionBus.publishError(err)
            prefs.update {
                it.copy(screenDetectionRunning = false, lastVisionStatus = "Permission Denied")
            }
            stopSelf()
            return START_NOT_STICKY
        }

        startMediaProjection(resultCode, resultData)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tearDownProjection()
        highlightOverlay?.hide()
        highlightOverlay = null
        serviceScope.cancel()
        handlerThread?.quitSafely()
        handlerThread = null
        bgHandler = null
        ScreenDetectionBus.clearAll()
        prefs.update {
            it.copy(
                screenDetectionRunning = false,
                lastDetectedEnemyCount = 0,
                lastVisionStatus = "Standby"
            )
        }
        prefs.appendLog("Screen Detection stopped")
        super.onDestroy()
    }

    private fun promoteToForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            201,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, ScreenDetectionService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            202,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(
            this,
            AsxarApplication.PROJECTION_CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_asxar_launcher)
            .setContentTitle("ASXAR_AZAM Screen Detection Active")
            .setContentText("Analyzing screen frames locally via MediaProjection.")
            .setContentIntent(pendingOpen)
            .addAction(0, "Stop", pendingStop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun startMediaProjection(resultCode: Int, resultData: Intent) {
        tearDownProjection()

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (manager == null) {
            val err = "MediaProjection service is not supported on this device."
            ScreenDetectionBus.publishError(err)
            prefs.update { it.copy(screenDetectionRunning = false, lastVisionStatus = "Unsupported") }
            stopSelf()
            return
        }

        val projection = try {
            manager.getMediaProjection(resultCode, resultData)
        } catch (se: SecurityException) {
            val err = "MediaProjection security error: ${se.localizedMessage ?: "denied"}"
            ScreenDetectionBus.publishError(err)
            prefs.update { it.copy(screenDetectionRunning = false, lastVisionStatus = "Error") }
            stopSelf()
            return
        } catch (e: Exception) {
            val err = "Failed to initialize MediaProjection: ${e.localizedMessage ?: "unknown"}"
            ScreenDetectionBus.publishError(err)
            prefs.update { it.copy(screenDetectionRunning = false, lastVisionStatus = "Error") }
            stopSelf()
            return
        }

        if (projection == null) {
            ScreenDetectionBus.publishError("Android returned null MediaProjection session.")
            prefs.update { it.copy(screenDetectionRunning = false, lastVisionStatus = "Unavailable") }
            stopSelf()
            return
        }

        mediaProjection = projection
        val worker = bgHandler ?: mainHandler
        projection.registerCallback(projectionCallback, worker)

        val metrics = resources.displayMetrics
        val rawW = metrics.widthPixels.coerceAtLeast(320)
        val rawH = metrics.heightPixels.coerceAtLeast(320)
        val scale = min(1f, 720f / max(rawW, rawH).toFloat())
        val capW = ((rawW * scale).roundToInt().coerceAtLeast(240) / 2) * 2
        val capH = ((rawH * scale).roundToInt().coerceAtLeast(240) / 2) * 2
        val dpi = metrics.densityDpi

        try {
            val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
            reader.setOnImageAvailableListener({ r ->
                handleAvailableImage(r)
            }, worker)
            imageReader = reader

            virtualDisplay = projection.createVirtualDisplay(
                "ASXAR_AZAM_Capture",
                capW,
                capH,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                worker
            )

            ScreenDetectionBus.clearError()
            prefs.update {
                it.copy(
                    screenDetectionRunning = true,
                    lastVisionStatus = "Live (${capW}x${capH})"
                )
            }
            prefs.appendLog("MediaProjection Screen Detection started (${capW}x${capH})")
        } catch (e: Exception) {
            val err = "VirtualDisplay failed: ${e.localizedMessage ?: "unsupported"}"
            ScreenDetectionBus.publishError(err)
            prefs.update { it.copy(screenDetectionRunning = false, lastVisionStatus = "Error") }
            stopSelf()
        }
    }

    private fun handleAvailableImage(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        } ?: return

        try {
            val state = prefs.state.value
            val now = SystemClock.elapsedRealtime()
            if (now - lastScanAtMs < state.visionScanIntervalMs.toLong()) {
                return
            }
            lastScanAtMs = now

            if (!state.enemyDetectionEnabled) {
                ScreenDetectionBus.clearAll()
                mainHandler.post { highlightOverlay?.hide() }
                return
            }

            val result = EnemyVisionAnalyzer.analyzeRgbaImage(image, state.visionSensitivity)
            val hasTargets = result.boxes.isNotEmpty()
            val showAlert = state.detectionAlertEnabled && hasTargets

            ScreenDetectionBus.publishScan(result, showAlert)

            mainHandler.post {
                highlightOverlay?.update(
                    boxes = result.boxes,
                    enabled = state.enemyHighlightEnabled,
                    alertPulse = showAlert
                )
                prefs.update { current ->
                    current.copy(
                        lastDetectedEnemyCount = result.boxes.size,
                        lastVisionProcessMs = result.processTimeMs,
                        screenDetectionsTotal = current.screenDetectionsTotal +
                            if (hasTargets && current.lastDetectedEnemyCount == 0) result.boxes.size else 0,
                        lastVisionStatus = if (hasTargets) {
                            "Detected: ${result.boxes.size}"
                        } else {
                            "Scanning (${result.processTimeMs}ms)"
                        }
                    )
                }
            }

            if (showAlert && now - lastAlertNotifAtMs >= 3200L) {
                lastAlertNotifAtMs = now
                postDetectionAlertNotification(
                    count = result.boxes.size,
                    zoneLabel = result.boxes.first().zoneLabel
                )
            }
        } catch (_: Exception) {
            // Keep capture loop resilient if a single frame buffer changes size
        } finally {
            image.close()
        }
    }

    private fun postDetectionAlertNotification(count: Int, zoneLabel: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            203,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val alertNotif = NotificationCompat.Builder(this, AsxarApplication.ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_asxar_launcher)
            .setContentTitle("Detection Alert · $count Enemy Object(s)")
            .setContentText("Visual signature spotted in $zoneLabel")
            .setContentIntent(pendingOpen)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm?.notify(ALERT_NOTIF_ID, alertNotif)
    }

    private fun tearDownProjection() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    companion object {
        private const val NOTIF_ID = 5051
        private const val ALERT_NOTIF_ID = 5052
        private const val ACTION_START = "com.asxar.azam.projection.START"
        private const val ACTION_STOP = "com.asxar.azam.projection.STOP"
        private const val EXTRA_RESULT_CODE = "extra_result_code"
        private const val EXTRA_RESULT_DATA = "extra_result_data"

        fun isMediaProjectionSupported(context: Context): Boolean {
            return context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) != null
        }

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, ScreenDetectionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenDetectionService::class.java))
        }
    }
}
