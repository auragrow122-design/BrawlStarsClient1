package com.asxar.azam.ui.screens.panels

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.performance.Force120FpsManager
import com.asxar.azam.telemetry.DeviceTelemetry
import com.asxar.azam.telemetry.DeviceTelemetrySnapshot
import com.asxar.azam.telemetry.LiveFrameMetrics
import com.asxar.azam.telemetry.LiveFrameMetricsTracker
import java.util.Locale
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarPrimaryButton
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

private data class BitmapAuditReport(
    val width: Int,
    val height: Int,
    val bushCoveragePct: Int,
    val combatAlertPct: Int,
    val avgLumaPct: Int,
    val recommendation: String
)

private fun analyzeScreenshotBitmap(bitmap: Bitmap): BitmapAuditReport {
    val stepX = (bitmap.width / 48).coerceAtLeast(1)
    val stepY = (bitmap.height / 27).coerceAtLeast(1)
    var samples = 0
    var greenSamples = 0
    var hotAlertSamples = 0
    var lumaSum = 0.0

    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            val r = android.graphics.Color.red(pixel)
            val g = android.graphics.Color.green(pixel)
            val b = android.graphics.Color.blue(pixel)

            lumaSum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            if (g > r + 24 && g > b + 18) greenSamples++
            if ((r > 185 && g < 110 && b < 110) || (r > 160 && b > 175 && g < 120)) {
                hotAlertSamples++
            }
            samples++
            x += stepX
        }
        y += stepY
    }

    val safeSamples = samples.coerceAtLeast(1)
    val bushPct = ((greenSamples * 100f) / safeSamples).roundToInt().coerceIn(0, 100)
    val alertPct = ((hotAlertSamples * 100f) / safeSamples).roundToInt().coerceIn(0, 100)
    val lumaPct = ((lumaSum * 100.0) / safeSamples).roundToInt().coerceIn(0, 100)

    val advice = when {
        alertPct >= 14 -> "High combat / objective density detected. Maintain lateral cover and avoid walking straight down mid-lane."
        bushPct >= 22 -> "Dense bush cover detected ($bushPct%). Check lateral brush with ranged shots before advancing."
        else -> "Balanced arena visibility ($lumaPct% brightness). Control central sightlines and track enemy cooldowns."
    }

    return BitmapAuditReport(
        width = bitmap.width,
        height = bitmap.height,
        bushCoveragePct = bushPct,
        combatAlertPct = alertPct,
        avgLumaPct = lumaPct,
        recommendation = advice
    )
}

@Composable
fun AiScreenAnalysisPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    var loadedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var report by remember { mutableStateOf<BitmapAuditReport?>(null) }
    var showTacticalGrid by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream)
                if (bmp != null) {
                    loadedBitmap = bmp
                    report = analyzeScreenshotBitmap(bmp)
                    errorMsg = null
                    prefs.update { it.copy(screensAnalyzedCount = it.screensAnalyzedCount + 1) }
                    prefs.appendLog("Analyzed screenshot (${bmp.width}x${bmp.height})")
                } else {
                    errorMsg = "Could not decode selected image file."
                }
            } ?: run { errorMsg = "Unable to open selected screenshot." }
        }.onFailure { err ->
            errorMsg = err.localizedMessage ?: "Failed to load screenshot."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "AI Screen Analysis",
            subtitle = "On-device screenshot pixel & tactical zone analyzer",
            onBack = onBack
        )

        AsxarPrimaryButton(
            text = if (loadedBitmap == null) "Select Brawl Stars Screenshot" else "Load Another Screenshot",
            primaryColor = primary,
            secondaryColor = secondary,
            onClick = { imagePicker.launch("image/*") }
        )

        if (errorMsg != null) {
            AsxarCard(borderColor = AsxarColors.NeonCrimson.copy(alpha = 0.5f)) {
                Text(
                    text = errorMsg ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AsxarColors.NeonCrimson
                )
            }
        }

        AsxarToggleRow(
            title = "3x3 Tactical Sector Grid",
            subtitle = "Overlays lane & mid-control grid lines on the loaded screenshot",
            checked = showTacticalGrid,
            accentColor = primary,
            onCheckedChange = { showTacticalGrid = it }
        )

        loadedBitmap?.let { bmp ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio((bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.6f, 2.2f))
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, primary.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            ) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Analyzed Brawl Stars screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (showTacticalGrid) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val thirdW = size.width / 3f
                        val thirdH = size.height / 3f
                        for (i in 1..2) {
                            drawLine(
                                color = primary.copy(alpha = 0.65f),
                                start = Offset(thirdW * i, 0f),
                                end = Offset(thirdW * i, size.height),
                                strokeWidth = 2f
                            )
                            drawLine(
                                color = secondary.copy(alpha = 0.65f),
                                start = Offset(0f, thirdH * i),
                                end = Offset(size.width, thirdH * i),
                                strokeWidth = 2f
                            )
                        }
                        drawCircle(
                            color = primary,
                            radius = 16f,
                            center = Offset(size.width / 2f, size.height / 2f),
                            style = Stroke(width = 2.5f)
                        )
                    }
                }
            }
        }

        report?.let { r ->
            AsxarCard(borderColor = secondary.copy(alpha = 0.5f)) {
                Text(
                    text = "Frame Telemetry (${r.width}x${r.height})",
                    style = MaterialTheme.typography.titleMedium,
                    color = primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricCol("Bush Cover", "${r.bushCoveragePct}%", AsxarColors.NeonEmerald)
                    MetricCol("Action / Threat", "${r.combatAlertPct}%", secondary)
                    MetricCol("Clarity", "${r.avgLumaPct}%", primary)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = r.recommendation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AsxarColors.TextPrimary
                )
            }
        } ?: AsxarCard {
            Text(
                text = "No Screenshot Selected",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pick a Brawl Stars screenshot from your device gallery to analyze resolution, bush density, combat intensity, and lane grid sectors.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }
    }
}

private enum class AndroidAimDifficulty(
    val label: String,
    val radiusPx: Float,
    val speedPxPerSec: Float,
    val durationSec: Int
) {
    RECRUIT("Recruit", 54f, 190f, 25),
    PRO("Pro", 38f, 310f, 35),
    MASTERS("Masters", 27f, 440f, 45)
}

@Composable
fun AimTrainingPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    var difficulty by remember { mutableStateOf(AndroidAimDifficulty.PRO) }
    var running by remember { mutableStateOf(false) }
    var timeLeftSec by remember { mutableIntStateOf(difficulty.durationSec) }
    var hits by remember { mutableIntStateOf(0) }
    var misses by remember { mutableIntStateOf(0) }
    var streak by remember { mutableIntStateOf(0) }
    var lastReactionMs by remember { mutableIntStateOf(0) }
    val reactionList = remember { mutableStateListOf<Int>() }
    var aimMetrics by remember {
        mutableStateOf(LiveFrameMetrics(60, 16.6f, 0f, 0))
    }
    val screenHz = remember { DeviceTelemetry.readSnapshot(context).displayRefreshHz }

    DisposableEffect(state.force120FpsEnabled) {
        val tracker = LiveFrameMetricsTracker(reportHintSession = state.force120FpsEnabled) { m ->
            aimMetrics = m
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    var arenaSize by remember { mutableStateOf(IntSize(600, 600)) }
    var targetX by remember { mutableStateOf(300f) }
    var targetY by remember { mutableStateOf(300f) }
    var velX by remember { mutableStateOf(240f) }
    var velY by remember { mutableStateOf(180f) }
    var spawnedAtMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    fun spawnNewTarget(w: Int, h: Int, diff: AndroidAimDifficulty) {
        val margin = diff.radiusPx + 20f
        val safeW = (w - margin * 2).coerceAtLeast(40f)
        val safeH = (h - margin * 2).coerceAtLeast(40f)
        targetX = margin + Random.nextFloat() * safeW
        targetY = margin + Random.nextFloat() * safeH
        val angle = Random.nextFloat() * (Math.PI * 2).toFloat()
        velX = kotlin.math.cos(angle) * diff.speedPxPerSec
        velY = kotlin.math.sin(angle) * diff.speedPxPerSec
        spawnedAtMs = SystemClock.elapsedRealtime()
    }

    LaunchedEffect(running, difficulty) {
        if (!running) return@LaunchedEffect
        val startMs = SystemClock.elapsedRealtime()
        val endMs = startMs + difficulty.durationSec * 1000L
        var lastFrameMs = startMs

        while (running) {
            withFrameMillis {
                val now = SystemClock.elapsedRealtime()
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                lastFrameMs = now

                val remSec = ((endMs - now + 999L) / 1000L).toInt().coerceAtLeast(0)
                timeLeftSec = remSec

                if (now >= endMs) {
                    running = false
                    val total = hits + misses
                    val acc = if (total > 0) (hits * 100) / total else 0
                    val avg = if (reactionList.isNotEmpty()) reactionList.average().roundToInt() else 0
                    prefs.recordAimDrill(avg, acc)
                    return@withFrameMillis
                }

                val pad = difficulty.radiusPx + 10f
                val maxW = (arenaSize.width - pad).coerceAtLeast(pad + 10f)
                val maxH = (arenaSize.height - pad).coerceAtLeast(pad + 10f)

                targetX += velX * dt
                targetY += velY * dt
                if (targetX < pad) {
                    targetX = pad
                    velX = kotlin.math.abs(velX)
                } else if (targetX > maxW) {
                    targetX = maxW
                    velX = -kotlin.math.abs(velX)
                }
                if (targetY < pad) {
                    targetY = pad
                    velY = kotlin.math.abs(velY)
                } else if (targetY > maxH) {
                    targetY = maxH
                    velY = -kotlin.math.abs(velY)
                }
            }
        }
    }

    val totalShots = hits + misses
    val accuracy = if (totalShots > 0) (hits * 100) / totalShots else 100

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsxarScreenHeader(
            title = "Aim Training",
            subtitle = "Moving target reaction & precision simulator",
            onBack = onBack
        )

        // Difficulty Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AndroidAimDifficulty.entries.forEach { tier ->
                val selected = difficulty == tier
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) primary.copy(alpha = 0.2f) else AsxarColors.CardSurface
                        )
                        .border(
                            1.dp,
                            if (selected) primary else AsxarColors.CardBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable(enabled = !running) {
                            difficulty = tier
                            timeLeftSec = tier.durationSec
                        }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tier.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) primary else AsxarColors.TextSecondary
                    )
                }
            }
        }

        // Live Stats Bar (Uncapped VSync Aim Arena)
        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol("Time", "${timeLeftSec}s", AsxarColors.TextPrimary)
                MetricCol("Accuracy", "${accuracy}%", secondary)
                MetricCol(
                    "Reaction",
                    if (lastReactionMs > 0) "${lastReactionMs}ms" else "--",
                    primary
                )
                MetricCol("UI / Screen", "${aimMetrics.vsyncFps} / ${screenHz}Hz", AsxarColors.NeonEmerald)
            }
        }

        // Interactive 60fps Canvas Arena
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF070B14))
                .border(1.dp, primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .onSizeChanged { arenaSize = it }
                .pointerInput(running, difficulty) {
                    detectTapGestures { offset ->
                        if (!running) return@detectTapGestures
                        val dist = hypot(offset.x - targetX, offset.y - targetY)
                        if (dist <= difficulty.radiusPx + 14f) {
                            val reaction = (SystemClock.elapsedRealtime() - spawnedAtMs)
                                .toInt()
                                .coerceAtLeast(50)
                            hits++
                            streak++
                            lastReactionMs = reaction
                            reactionList.add(reaction)
                            spawnNewTarget(arenaSize.width, arenaSize.height, difficulty)
                        } else {
                            misses++
                            streak = 0
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 56f
                var gx = step
                while (gx < size.width) {
                    drawLine(
                        color = primary.copy(alpha = 0.08f),
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = 1f
                    )
                    gx += step
                }
                var gy = step
                while (gy < size.height) {
                    drawLine(
                        color = primary.copy(alpha = 0.08f),
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1f
                    )
                    gy += step
                }

                if (running) {
                    drawCircle(
                        color = secondary.copy(alpha = 0.25f),
                        radius = difficulty.radiusPx + 12f,
                        center = Offset(targetX, targetY)
                    )
                    drawCircle(
                        color = primary,
                        radius = difficulty.radiusPx,
                        center = Offset(targetX, targetY)
                    )
                    drawCircle(
                        color = Color.White,
                        radius = difficulty.radiusPx * 0.28f,
                        center = Offset(targetX, targetY)
                    )
                }
            }

            if (!running) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (reactionList.isEmpty()) "Tap Start to Begin Drill" else "Drill Finished · ${accuracy}% Accuracy",
                        style = MaterialTheme.typography.titleMedium,
                        color = AsxarColors.TextPrimary
                    )
                    if (reactionList.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Avg Reaction: ${reactionList.average().roundToInt()} ms · Hits: $hits",
                            style = MaterialTheme.typography.labelMedium,
                            color = primary
                        )
                    }
                }
            }
        }

        AsxarPrimaryButton(
            text = if (running) "Stop & Save Drill" else "Start ${difficulty.label} Drill",
            primaryColor = primary,
            secondaryColor = secondary,
            onClick = {
                if (running) {
                    running = false
                    val total = hits + misses
                    val acc = if (total > 0) (hits * 100) / total else 0
                    val avg = if (reactionList.isNotEmpty()) reactionList.average().roundToInt() else 0
                    if (total > 0) prefs.recordAimDrill(avg, acc)
                } else {
                    hits = 0
                    misses = 0
                    streak = 0
                    lastReactionMs = 0
                    reactionList.clear()
                    timeLeftSec = difficulty.durationSec
                    spawnNewTarget(arenaSize.width, arenaSize.height, difficulty)
                    running = true
                }
            }
        )
    }
}

@Composable
fun PlayerStatisticsPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    val totalGames = state.loggedWins + state.loggedLosses
    val winRate = if (totalGames > 0) (state.loggedWins * 100) / totalGames else 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Player Statistics",
            subtitle = "Local training benchmarks & match tracker",
            onBack = onBack
        )

        AsxarCard(borderColor = primary.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol("Launches", "${state.gameLaunchCount}", primary)
                MetricCol("Aim Drills", "${state.aimDrillsCompleted}", secondary)
                MetricCol("Screens", "${state.screensAnalyzedCount}", AsxarColors.NeonEmerald)
            }
        }

        AsxarCard(borderColor = secondary.copy(alpha = 0.4f)) {
            Text(
                text = "Aim Calibration Records",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol(
                    "Best Avg Reaction",
                    if (state.bestAimReactionMs > 0) "${state.bestAimReactionMs} ms" else "--",
                    primary
                )
                MetricCol(
                    "Best Accuracy",
                    if (state.bestAimAccuracy > 0) "${state.bestAimAccuracy}%" else "--",
                    secondary
                )
            }
        }

        AsxarCard {
            Text(
                text = "Match Session Tracker",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol("Wins", "${state.loggedWins}", AsxarColors.NeonEmerald)
                MetricCol("Losses", "${state.loggedLosses}", AsxarColors.NeonCrimson)
                MetricCol("Win Rate", "${winRate}%", primary)
                MetricCol(
                    "Trophy Net",
                    if (state.trophyDelta >= 0) "+${state.trophyDelta}" else "${state.trophyDelta}",
                    secondary
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    AsxarPrimaryButton(
                        text = "+ Win (+8)",
                        primaryColor = AsxarColors.NeonEmerald,
                        secondaryColor = primary,
                        onClick = { prefs.recordMatchOutcome(win = true, trophies = 8) }
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    AsxarPrimaryButton(
                        text = "+ Loss (-6)",
                        primaryColor = AsxarColors.NeonCrimson,
                        secondaryColor = secondary,
                        onClick = { prefs.recordMatchOutcome(win = false, trophies = -6) }
                    )
                }
            }
        }
    }
}

@Composable
fun PerformanceMonitorPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    var snapshot by remember { mutableStateOf<DeviceTelemetrySnapshot>(DeviceTelemetry.readSnapshot(context)) }
    var frameMetrics by remember {
        mutableStateOf(LiveFrameMetrics(snapshot.displayRefreshHz, 16.6f, 0f, 0))
    }

    val force120Active = state.force120FpsEnabled || state.fps120ModeEnabled

    DisposableEffect(force120Active) {
        val tracker = LiveFrameMetricsTracker(reportHintSession = force120Active) { m ->
            frameMetrics = m
        }
        tracker.start()
        onDispose { tracker.stop() }
    }

    LaunchedEffect(Unit) {
        while (true) {
            snapshot = DeviceTelemetry.readSnapshot(context)
            delay(1000L)
        }
    }

    val ramUsageFraction = if (snapshot.totalRamMb > 0) {
        (snapshot.usedRamMb.toFloat() / snapshot.totalRamMb.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "Performance Monitor",
            subtitle = "Real VSync FPS, Display Hz, Temp & RAM Telemetry",
            onBack = onBack
        )

        AsxarCard(borderColor = primary.copy(alpha = 0.45f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol(
                    "Real UI FPS",
                    "${frameMetrics.vsyncFps} (${String.format(Locale.US, "%.1f", frameMetrics.avgFrameMs)}ms)",
                    primary
                )
                MetricCol("Display Hz", "${snapshot.displayRefreshHz} Hz", secondary)
                MetricCol(
                    "Temp / Bat",
                    "${snapshot.batteryTempC.roundToInt()}°C · ${snapshot.batteryPercent}%",
                    if (snapshot.batteryTempC >= 42f) AsxarColors.NeonAmber else AsxarColors.NeonEmerald
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Status: ${snapshot.performanceStatus} · Modes: ${snapshot.supportedRefreshRatesHz.joinToString(", ") { "${it}Hz" }}",
                style = MaterialTheme.typography.labelMedium,
                color = AsxarColors.TextSecondary
            )
        }

        AsxarToggleRow(
            title = "FORCE 120 FPS MODE",
            subtitle = if (snapshot.supports120Hz) {
                "Requests 120Hz display mode, Sustained Performance & Hint Session"
            } else {
                "Max screen rate: ${snapshot.maxRefreshHz} Hz · Exp 60Hz: ${if (state.experimental60HzMode) "ON" else "OFF"}"
            },
            checked = force120Active,
            accentColor = primary,
            onCheckedChange = { enable ->
                prefs.update {
                    it.copy(
                        force120FpsEnabled = enable,
                        fps120ModeEnabled = enable
                    )
                }
                if (activity != null) {
                    Force120FpsManager.applyForce120Fps(activity, enable, state.experimental60HzMode)
                }
                prefs.appendLog(
                    if (enable) "FORCE 120 FPS ON"
                    else "FORCE 120 FPS OFF · Original settings restored"
                )
            }
        )

        if (force120Active && !snapshot.supports120Hz) {
            AsxarCard(
                borderColor = AsxarColors.NeonAmber.copy(alpha = 0.6f),
                onClick = { DeviceTelemetry.openDisplaySettings(context) }
            ) {
                Text(
                    text = "Warning: 120Hz Not Supported",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.NeonAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "This device reports a maximum display refresh rate of ${snapshot.maxRefreshHz} Hz. Tap to open Android Display Settings.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            }
        }

        AsxarToggleRow(
            title = "PERFORMANCE MODE",
            subtitle = "Reduces UI shader/glow animations for faster response",
            checked = state.performanceModeEnabled,
            accentColor = secondary,
            onCheckedChange = { enable ->
                prefs.update { it.copy(performanceModeEnabled = enable) }
                prefs.appendLog("Performance Mode ${if (enable) "ON" else "OFF"}")
            }
        )

        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "System RAM Usage",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${snapshot.usedRamMb} / ${snapshot.totalRamMb} MB",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { ramUsageFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = primary,
                trackColor = AsxarColors.SurfaceDark
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Available: ${snapshot.availRamMb} MB · Low Memory Flag: ${if (snapshot.lowMemory) "YES" else "NO"}",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        AsxarCard {
            Text(
                text = "Device Hardware Profile",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Device: ${snapshot.deviceModel}",
                style = MaterialTheme.typography.bodyMedium,
                color = AsxarColors.TextSecondary
            )
            Text(
                text = "OS: ${snapshot.androidVersion}",
                style = MaterialTheme.typography.bodyMedium,
                color = AsxarColors.TextSecondary
            )
            Text(
                text = "Power: ${if (snapshot.isCharging) "Charging" else "On Battery"}",
                style = MaterialTheme.typography.bodyMedium,
                color = AsxarColors.TextSecondary
            )
        }
    }
}

@Composable
private fun MetricCol(
    label: String,
    value: String,
    valueColor: Color
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
            color = AsxarColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor
        )
    }
}
