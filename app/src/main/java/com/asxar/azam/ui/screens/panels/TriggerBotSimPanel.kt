package com.asxar.azam.ui.screens.panels

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import com.asxar.azam.ui.theme.primaryAccentFor
import com.asxar.azam.ui.theme.secondaryAccentFor
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class SimEnemyBot(
    val id: Int,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var wasInZone: Boolean = false
)

@Composable
fun TriggerBotSimPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val primary = primaryAccentFor(state.accentTheme)
    val secondary = secondaryAccentFor(state.accentTheme)

    val botEnabled = state.triggerBotSimEnabled
    val autoShootEnabled = state.triggerBotAutoShootEnabled
    val sensitivity = state.triggerBotSensitivity
    val reactionDelayMs = state.triggerBotReactionDelayMs

    var arenaSize by remember { mutableStateOf(IntSize(640, 460)) }
    var botCount by remember { mutableIntStateOf(2) }
    var frameTicker by remember { mutableLongStateOf(0L) }

    val simBots = remember {
        mutableStateListOf(
            SimEnemyBot(1, 110f, 160f, 225f, 115f),
            SimEnemyBot(2, 520f, 290f, -210f, -130f),
            SimEnemyBot(3, 180f, 350f, 195f, -155f)
        )
    }

    var enemyDetected by remember { mutableStateOf(false) }
    var activeTargetId by remember { mutableIntStateOf(-1) }
    var lockStartedAtMs by remember { mutableLongStateOf(0L) }
    var lockProgress by remember { mutableFloatStateOf(0f) }

    var autoShootFiring by remember { mutableStateOf(false) }
    var lastShotFlashAt by remember { mutableLongStateOf(0L) }
    var lastShotCooldownAt by remember { mutableLongStateOf(0L) }
    var lastTracerEndX by remember { mutableFloatStateOf(320f) }
    var lastTracerEndY by remember { mutableFloatStateOf(230f) }

    var simDetections by remember { mutableIntStateOf(0) }
    var simShots by remember { mutableIntStateOf(0) }
    var lastShotDelayMs by remember { mutableIntStateOf(0) }
    val simEvents = remember { mutableStateListOf<String>() }

    fun pushSimEvent(msg: String) {
        simEvents.add(0, msg)
        if (simEvents.size > 4) {
            simEvents.removeAt(simEvents.lastIndex)
        }
    }

    fun respawnBot(bot: SimEnemyBot, w: Int, h: Int, aimTowardCenter: Boolean = false) {
        val margin = 44f
        val safeW = w.toFloat().coerceAtLeast(240f)
        val safeH = h.toFloat().coerceAtLeast(220f)
        val spawnLeft = Random.nextBoolean()
        bot.x = if (spawnLeft) margin else (safeW - margin).coerceAtLeast(margin + 40f)
        bot.y = margin + Random.nextFloat() * (safeH - margin * 2).coerceAtLeast(40f)
        val speed = 215f + Random.nextFloat() * 115f
        val angle = if (aimTowardCenter) {
            atan2((safeH / 2f) - bot.y, (safeW / 2f) - bot.x) + (Random.nextFloat() - 0.5f) * 0.35f
        } else if (spawnLeft) {
            (Random.nextFloat() - 0.5f) * 1.1f
        } else {
            Math.PI.toFloat() + (Random.nextFloat() - 0.5f) * 1.1f
        }
        bot.vx = cos(angle) * speed
        bot.vy = sin(angle) * speed
        bot.wasInZone = false
    }

    // Unthrottled VSync simulation loop (respects native 60Hz/120Hz rate)
    LaunchedEffect(botEnabled, autoShootEnabled, sensitivity, reactionDelayMs, botCount) {
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameNs ->
                val nowMs = SystemClock.elapsedRealtime()
                val dt = if (lastFrameNs == 0L) {
                    0.016f
                } else {
                    ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                lastFrameNs = frameNs

                val w = arenaSize.width.toFloat().coerceAtLeast(240f)
                val h = arenaSize.height.toFloat().coerceAtLeast(220f)
                val cx = w / 2f
                val cy = h / 2f
                val detectRadius = 42f + sensitivity * 115f
                val pad = 30f

                var closestInZone: SimEnemyBot? = null
                var closestDist = Float.MAX_VALUE

                for (i in 0 until botCount.coerceIn(1, simBots.size)) {
                    val bot = simBots[i]
                    bot.x += bot.vx * dt
                    bot.y += bot.vy * dt

                    if (bot.x < pad) {
                        bot.x = pad
                        bot.vx = abs(bot.vx)
                    } else if (bot.x > w - pad) {
                        bot.x = w - pad
                        bot.vx = -abs(bot.vx)
                    }
                    if (bot.y < pad) {
                        bot.y = pad
                        bot.vy = abs(bot.vy)
                    } else if (bot.y > h - pad) {
                        bot.y = h - pad
                        bot.vy = -abs(bot.vy)
                    }

                    val dist = hypot(bot.x - cx, bot.y - cy)
                    val inZone = dist <= detectRadius + 20f

                    if (botEnabled && inZone && !bot.wasInZone) {
                        simDetections++
                        pushSimEvent("ENEMY DETECTED · Target #${bot.id} entered zone")
                    }
                    bot.wasInZone = botEnabled && inZone

                    if (botEnabled && inZone && dist < closestDist) {
                        closestDist = dist
                        closestInZone = bot
                    }
                }

                if (botEnabled && closestInZone != null) {
                    enemyDetected = true
                    if (activeTargetId != closestInZone.id) {
                        activeTargetId = closestInZone.id
                        lockStartedAtMs = nowMs
                    }

                    val elapsedInZone = (nowMs - lockStartedAtMs).coerceAtLeast(0L)
                    lockProgress = if (reactionDelayMs <= 0) {
                        1f
                    } else {
                        (elapsedInZone.toFloat() / reactionDelayMs.toFloat()).coerceIn(0f, 1f)
                    }

                    if (autoShootEnabled &&
                        elapsedInZone >= reactionDelayMs.toLong() &&
                        nowMs - lastShotCooldownAt >= 360L
                    ) {
                        lastShotCooldownAt = nowMs
                        lastShotFlashAt = nowMs
                        lastTracerEndX = closestInZone.x
                        lastTracerEndY = closestInZone.y
                        lastShotDelayMs = elapsedInZone.toInt()
                        simShots++
                        autoShootFiring = true
                        pushSimEvent("AUTO SHOOT #$simShots · Hit Target #${closestInZone.id} (${lastShotDelayMs}ms)")
                        respawnBot(closestInZone, arenaSize.width, arenaSize.height, aimTowardCenter = false)
                        activeTargetId = -1
                        lockStartedAtMs = nowMs
                        lockProgress = 0f
                    } else {
                        autoShootFiring = (nowMs - lastShotFlashAt) < 200L
                    }
                } else {
                    enemyDetected = false
                    activeTargetId = -1
                    lockStartedAtMs = 0L
                    lockProgress = 0f
                    autoShootFiring = (nowMs - lastShotFlashAt) < 200L
                }

                frameTicker = frameNs
            }
        }
    }

    val botStatusColor by animateColorAsState(
        targetValue = if (botEnabled) AsxarColors.NeonEmerald else AsxarColors.NeonCrimson,
        animationSpec = tween(160),
        label = "botStatusColor"
    )

    val detectStatusColor by animateColorAsState(
        targetValue = when {
            !botEnabled -> AsxarColors.TextMuted
            enemyDetected -> AsxarColors.NeonCrimson
            else -> primary
        },
        animationSpec = tween(120),
        label = "detectStatusColor"
    )

    val shootStatusColor by animateColorAsState(
        targetValue = when {
            !botEnabled || !autoShootEnabled -> AsxarColors.TextMuted
            autoShootFiring -> primary
            else -> AsxarColors.NeonEmerald
        },
        animationSpec = tween(120),
        label = "shootStatusColor"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AsxarScreenHeader(
            title = "TRIGGER BOT",
            subtitle = "Isolated Test Simulation · Never Touches Real Brawl Stars",
            onBack = onBack
        )

        // BOT ACTIVE / BOT DISABLED Banner + Quick Action
        AsxarCard(borderColor = botStatusColor.copy(alpha = 0.65f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = if (botEnabled) "BOT ACTIVE" else "BOT DISABLED",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp
                        ),
                        color = botStatusColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Runs strictly inside this offline simulation arena. Zero interference with Brawl Stars.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = AsxarColors.TextSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(botStatusColor.copy(alpha = 0.16f))
                        .border(1.dp, botStatusColor, RoundedCornerShape(10.dp))
                        .clickable {
                            val next = !botEnabled
                            prefs.update { it.copy(triggerBotSimEnabled = next) }
                            prefs.appendLog(
                                if (next) "Trigger Bot Simulation: BOT ACTIVE"
                                else "Trigger Bot Simulation: BOT DISABLED"
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (botEnabled) "DISABLE" else "ENABLE",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = botStatusColor
                    )
                }
            }
        }

        // Master BOT Switch + AUTO SHOOT ON/OFF Switch
        AsxarToggleRow(
            title = "Trigger Bot Simulation",
            subtitle = "ENABLE / DISABLE real-time enemy detection inside the test arena",
            checked = botEnabled,
            accentColor = AsxarColors.NeonEmerald,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(triggerBotSimEnabled = enabled) }
                prefs.appendLog(
                    if (enabled) "Trigger Bot Simulation: BOT ACTIVE"
                    else "Trigger Bot Simulation: BOT DISABLED"
                )
            }
        )

        AsxarToggleRow(
            title = "AUTO SHOOT",
            subtitle = if (autoShootEnabled) {
                "ON · Automatically triggers simulated shot after ${reactionDelayMs}ms Reaction Delay"
            } else {
                "OFF · Enemy detection stays active without automatic firing"
            },
            checked = autoShootEnabled,
            accentColor = primary,
            onCheckedChange = { enabled ->
                prefs.update { it.copy(triggerBotAutoShootEnabled = enabled) }
                prefs.appendLog("Trigger Sim Auto Shoot ${if (enabled) "ON" else "OFF"}")
            }
        )

        // INTERFACE STATUS CARDS: ENEMY DETECTED / NO ENEMY & AUTO SHOOT ACTIVE
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = detectStatusColor.copy(alpha = 0.6f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(detectStatusColor)
                    )
                    Text(
                        text = "ENEMY DETECTION",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        color = AsxarColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (botEnabled && enemyDetected) "ENEMY DETECTED" else "NO ENEMY",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = detectStatusColor
                )
            }

            AsxarCard(
                modifier = Modifier.weight(1f),
                borderColor = shootStatusColor.copy(alpha = 0.6f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(shootStatusColor)
                    )
                    Text(
                        text = "AUTO SHOOT",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                        color = AsxarColors.TextMuted
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = when {
                        !autoShootEnabled -> "AUTO SHOOT OFF"
                        !botEnabled -> "STANDBY"
                        autoShootFiring -> "FIRING SHOT!"
                        else -> "AUTO SHOOT ACTIVE"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = shootStatusColor
                )
            }
        }

        // COUNTERS: Detections & Test Shots & Reaction Delay
        AsxarCard(borderColor = secondary.copy(alpha = 0.4f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SimMetric("Detections", "$simDetections", primary)
                SimMetric("Test Shots", "$simShots", AsxarColors.NeonEmerald)
                SimMetric(
                    "Last Lock",
                    if (lastShotDelayMs > 0) "${lastShotDelayMs} ms" else "${reactionDelayMs} ms",
                    secondary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(AsxarColors.SurfaceDark)
                        .border(1.dp, AsxarColors.CardBorder, RoundedCornerShape(8.dp))
                        .clickable {
                            simDetections = 0
                            simShots = 0
                            lastShotDelayMs = 0
                            simEvents.clear()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelMedium,
                        color = primary
                    )
                }
            }
        }

        // DETECTION SENSITIVITY SLIDER
        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Detection Sensitivity",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${(sensitivity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = primary
                )
            }
            Slider(
                value = sensitivity,
                onValueChange = { value ->
                    prefs.update { it.copy(triggerBotSensitivity = value) }
                },
                valueRange = 0.2f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = primary,
                    activeTrackColor = primary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
            Text(
                text = "Resizes the visual detection radius (${(42f + sensitivity * 115f).roundToInt()}px) around the center reticle.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // REACTION DELAY SLIDER
        AsxarCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Reaction Delay",
                    style = MaterialTheme.typography.titleMedium,
                    color = AsxarColors.TextPrimary
                )
                Text(
                    text = "${reactionDelayMs} ms",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondary
                )
            }
            Slider(
                value = reactionDelayMs.toFloat(),
                onValueChange = { value ->
                    prefs.update {
                        it.copy(triggerBotReactionDelayMs = value.roundToInt().coerceIn(0, 400))
                    }
                },
                valueRange = 0f..400f,
                colors = SliderDefaults.colors(
                    thumbColor = secondary,
                    activeTrackColor = secondary,
                    inactiveTrackColor = AsxarColors.SurfaceDark
                )
            )
            Text(
                text = "Time target must remain inside the detection zone before simulated Auto Shoot fires.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // ARENA CONTROLS: Bot Count & Instant Test Spawn
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(1, 2, 3).forEach { count ->
                val selected = botCount == count
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) primary.copy(alpha = 0.2f) else AsxarColors.CardSurface)
                        .border(
                            1.dp,
                            if (selected) primary else AsxarColors.CardBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { botCount = count }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$count ${if (count == 1) "Bot" else "Bots"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) primary else AsxarColors.TextSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(secondary.copy(alpha = 0.18f))
                    .border(1.dp, secondary.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .clickable {
                        for (i in 0 until botCount.coerceIn(1, simBots.size)) {
                            respawnBot(simBots[i], arenaSize.width, arenaSize.height, aimTowardCenter = true)
                        }
                        pushSimEvent("Spawned $botCount test target(s) toward detection zone")
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Test Wave",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = secondary
                )
            }
        }

        // INTERACTIVE SIMULATION ARENA CANVAS
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF060912))
                .border(
                    width = 1.5.dp,
                    color = when {
                        botEnabled && enemyDetected -> AsxarColors.NeonCrimson.copy(alpha = 0.85f)
                        botEnabled -> botStatusColor.copy(alpha = 0.55f)
                        else -> AsxarColors.CardBorder
                    },
                    shape = RoundedCornerShape(16.dp)
                )
                .onSizeChanged { arenaSize = it }
                .pointerInput(botCount) {
                    detectTapGestures { offset ->
                        for (i in 0 until botCount.coerceIn(1, simBots.size)) {
                            val bot = simBots[i]
                            if (hypot(offset.x - bot.x, offset.y - bot.y) <= 44f) {
                                simShots++
                                lastShotFlashAt = SystemClock.elapsedRealtime()
                                lastTracerEndX = bot.x
                                lastTracerEndY = bot.y
                                pushSimEvent("Manual Test Shot #$simShots · Hit Target #${bot.id}")
                                respawnBot(bot, arenaSize.width, arenaSize.height, aimTowardCenter = false)
                                break
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Keep canvas bound to frameTicker for smooth 60/120fps rendering
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTicker

                val step = 48f
                var gx = step
                while (gx < size.width) {
                    drawLine(
                        color = primary.copy(alpha = 0.07f),
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = 1f
                    )
                    gx += step
                }
                var gy = step
                while (gy < size.height) {
                    drawLine(
                        color = primary.copy(alpha = 0.07f),
                        start = Offset(0f, gy),
                        end = Offset(size.width, gy),
                        strokeWidth = 1f
                    )
                    gy += step
                }

                val cx = size.width / 2f
                val cy = size.height / 2f
                val detectRadius = 42f + sensitivity * 115f

                // Visual Detection Area (Filled Zone + Outer Radar Ring)
                drawCircle(
                    color = when {
                        !botEnabled -> AsxarColors.TextMuted.copy(alpha = 0.05f)
                        enemyDetected -> AsxarColors.NeonCrimson.copy(alpha = 0.16f)
                        else -> primary.copy(alpha = 0.09f)
                    },
                    radius = detectRadius,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = when {
                        !botEnabled -> AsxarColors.TextMuted.copy(alpha = 0.35f)
                        enemyDetected -> AsxarColors.NeonCrimson
                        else -> primary.copy(alpha = 0.65f)
                    },
                    radius = detectRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5f)
                )

                // Center Crosshair
                drawLine(primary, Offset(cx - 14f, cy), Offset(cx + 14f, cy), strokeWidth = 2.5f)
                drawLine(primary, Offset(cx, cy - 14f), Offset(cx, cy + 14f), strokeWidth = 2.5f)

                // Tracer + Impact Ring when Shot Triggers
                if (autoShootFiring) {
                    drawLine(
                        color = Color(0xFF00D2FF),
                        start = Offset(cx, cy),
                        end = Offset(lastTracerEndX, lastTracerEndY),
                        strokeWidth = 4.5f
                    )
                    drawCircle(
                        color = Color(0xFF00D2FF).copy(alpha = 0.6f),
                        radius = 30f,
                        center = Offset(lastTracerEndX, lastTracerEndY),
                        style = Stroke(width = 3f)
                    )
                }

                // Draw Active Simulated Enemy Targets
                for (i in 0 until botCount.coerceIn(1, simBots.size)) {
                    val bot = simBots[i]
                    val inZone = botEnabled && hypot(bot.x - cx, bot.y - cy) <= detectRadius + 20f
                    val targetColor = if (inZone) AsxarColors.NeonCrimson else secondary

                    drawCircle(
                        color = targetColor.copy(alpha = 0.24f),
                        radius = 30f,
                        center = Offset(bot.x, bot.y)
                    )
                    drawCircle(
                        color = targetColor,
                        radius = 18f,
                        center = Offset(bot.x, bot.y)
                    )
                    drawRect(
                        color = targetColor,
                        topLeft = Offset(bot.x - 24f, bot.y - 24f),
                        size = Size(48f, 48f),
                        style = Stroke(width = 2f)
                    )

                    // Reaction Delay Lock-On Progress Arc
                    if (inZone && bot.id == activeTargetId && autoShootEnabled && lockProgress > 0f) {
                        drawArc(
                            color = AsxarColors.NeonEmerald,
                            startAngle = -90f,
                            sweepAngle = 360f * lockProgress,
                            useCenter = false,
                            topLeft = Offset(bot.x - 32f, bot.y - 32f),
                            size = Size(64f, 64f),
                            style = Stroke(width = 4f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (botEnabled && enemyDetected) "ENEMY DETECTED" else "ZONE READY",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (botEnabled && enemyDetected) AsxarColors.NeonCrimson else primary
                )
                Text(
                    text = "DETECT: $simDetections · SHOTS: $simShots",
                    style = MaterialTheme.typography.labelMedium,
                    color = AsxarColors.TextPrimary
                )
            }
        }

        // LIVE SIMULATION EVENT LOG
        AsxarCard(borderColor = AsxarColors.CardBorder) {
            Text(
                text = "Simulation Event Feed",
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (simEvents.isEmpty()) {
                Text(
                    text = "Enable BOT ACTIVE or tap Test Wave / targets in the arena to log simulated detections and shots.",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = AsxarColors.TextSecondary
                )
            } else {
                simEvents.forEach { entry ->
                    Text(
                        text = "• $entry",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = if (entry.startsWith("AUTO SHOOT")) AsxarColors.NeonEmerald else AsxarColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SimMetric(label: String, value: String, color: Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
            color = AsxarColors.TextMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = color
        )
    }
}
