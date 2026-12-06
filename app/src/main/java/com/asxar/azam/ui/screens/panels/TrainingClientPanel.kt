package com.asxar.azam.ui.screens.panels

import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.AsxarState
import com.asxar.azam.data.DodgeDirectionMode
import com.asxar.azam.data.TargetSelectionMode
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class TrainingTab(val label: String) {
    AUTO_AIM("AUTO AIM"),
    TRIGGER("TRIGGER"),
    DODGE("DODGE"),
    ESP("ESP"),
    SETTINGS("AIM & CFG")
}

private data class ArenaBot(
    val id: Int,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var hp: Float = 100f,
    val maxHp: Float = 100f,
    var nextFireAtMs: Long = 0L
)

private data class ArenaProjectile(
    val isPlayer: Boolean,
    var x: Float,
    var y: Float,
    val vx: Float,
    val vy: Float,
    var alive: Boolean = true
)

private fun normalizeAngle(rad: Float): Float {
    var a = rad
    while (a > PI.toFloat()) a -= (2.0 * PI).toFloat()
    while (a < -PI.toFloat()) a += (2.0 * PI).toFloat()
    return a
}

@Composable
fun TrainingClientPanel(
    state: AsxarState,
    prefs: AppPreferences,
    onBack: () -> Unit
) {
    val redAccent = AsxarColors.NeonCrimson
    val purpleAccent = AsxarColors.NeonPurple

    var selectedTab by remember { mutableStateOf(TrainingTab.AUTO_AIM) }
    var simRunning by remember { mutableStateOf(true) }
    var arenaSize by remember { mutableStateOf(IntSize(680, 500)) }
    var frameTicker by remember { mutableLongStateOf(0L) }

    var playerX by remember { mutableFloatStateOf(340f) }
    var playerY by remember { mutableFloatStateOf(350f) }
    var aimAngleRad by remember { mutableFloatStateOf((-PI / 2.0).toFloat()) }
    var lockedTargetId by remember { mutableIntStateOf(-1) }
    var dodgeActiveUntilMs by remember { mutableLongStateOf(0L) }
    var dodgeVecX by remember { mutableFloatStateOf(0f) }
    var dodgeVecY by remember { mutableFloatStateOf(0f) }

    var shotsFired by remember { mutableIntStateOf(0) }
    var hitsLanded by remember { mutableIntStateOf(0) }
    var dodgesDone by remember { mutableIntStateOf(0) }
    var botsEliminated by remember { mutableIntStateOf(0) }

    var triggerAlignedSinceMs by remember { mutableLongStateOf(0L) }
    var lastPlayerFireAtMs by remember { mutableLongStateOf(0L) }
    var lastAutoDodgeAtMs by remember { mutableLongStateOf(0L) }
    var customPresetName by remember { mutableStateOf("") }
    var presetRefreshKey by remember { mutableIntStateOf(0) }

    val bots = remember {
        mutableStateListOf(
            ArenaBot(1, 140f, 110f, 125f, 65f, 100f),
            ArenaBot(2, 520f, 130f, -110f, 75f, 80f),
            ArenaBot(3, 330f, 90f, 95f, -85f, 65f)
        )
    }
    val projectiles = remember { mutableStateListOf<ArenaProjectile>() }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = android.graphics.Color.parseColor("#F1F5F9")
        }
    }

    fun respawnArenaBot(bot: ArenaBot, w: Float, h: Float) {
        val margin = 44f
        val safeW = w.coerceAtLeast(240f)
        val safeH = h.coerceAtLeast(220f)
        bot.x = margin + Random.nextFloat() * (safeW - margin * 2f).coerceAtLeast(40f)
        bot.y = margin + Random.nextFloat() * (safeH * 0.52f).coerceAtLeast(40f)
        val speed = 105f + Random.nextFloat() * 70f
        val ang = Random.nextFloat() * (2f * PI.toFloat())
        bot.vx = cos(ang) * speed
        bot.vy = sin(ang) * speed
        bot.hp = bot.maxHp
        bot.nextFireAtMs = SystemClock.elapsedRealtime() + 900L + Random.nextLong(900L)
    }

    fun resetArena() {
        val w = arenaSize.width.toFloat().coerceAtLeast(320f)
        val h = arenaSize.height.toFloat().coerceAtLeast(260f)
        playerX = w / 2f
        playerY = h * 0.72f
        aimAngleRad = (-PI / 2.0).toFloat()
        projectiles.clear()
        bots.forEachIndexed { idx, b ->
            b.x = (w * (0.22f + idx * 0.28f)).coerceIn(44f, w - 44f)
            b.y = (h * (0.20f + (idx % 2) * 0.12f)).coerceIn(44f, h * 0.55f)
            b.hp = b.maxHp
            b.nextFireAtMs = SystemClock.elapsedRealtime() + 700L + idx * 450L
        }
        shotsFired = 0
        hitsLanded = 0
        dodgesDone = 0
        botsEliminated = 0
    }

    LaunchedEffect(
        simRunning,
        state.tcAutoAimEnabled,
        state.tcAimRadiusPx,
        state.tcAimSpeed,
        state.tcAimFovDeg,
        state.tcAimSmoothness,
        state.tcTargetSelection,
        state.tcTriggerBotEnabled,
        state.tcTriggerDelayMs,
        state.tcTriggerSensitivity,
        state.tcAutoDodgeEnabled,
        state.tcDodgeDirection,
        state.tcDodgeReactionMs
    ) {
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNs = ns

                if (simRunning) {
                    val nowMs = SystemClock.elapsedRealtime()
                    val w = arenaSize.width.toFloat().coerceAtLeast(280f)
                    val h = arenaSize.height.toFloat().coerceAtLeast(240f)
                    val pad = 32f

                    playerX = playerX.coerceIn(pad, w - pad)
                    playerY = playerY.coerceIn(pad, h - pad)

                    // 1. Update Bots & Fire Enemy Projectiles
                    bots.forEach { bot ->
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
                        } else if (bot.y > h * 0.62f) {
                            bot.y = h * 0.62f
                            bot.vy = -abs(bot.vy)
                        }

                        if (nowMs >= bot.nextFireAtMs) {
                            bot.nextFireAtMs = nowMs + 1350L + Random.nextLong(950L)
                            val ang = atan2(playerY - bot.y, playerX - bot.x)
                            val projSpeed = 270f
                            projectiles.add(
                                ArenaProjectile(
                                    isPlayer = false,
                                    x = bot.x,
                                    y = bot.y,
                                    vx = cos(ang) * projSpeed,
                                    vy = sin(ang) * projSpeed
                                )
                            )
                        }
                    }

                    // 2. AUTO DODGE Evasion against incoming enemy projectiles
                    if (state.tcAutoDodgeEnabled && nowMs - lastAutoDodgeAtMs >= state.tcDodgeReactionMs.toLong() + 180L) {
                        val dangerRadius = 62f + ((360 - state.tcDodgeReactionMs).coerceAtLeast(20) * 0.35f)
                        var incomingThreat: ArenaProjectile? = null
                        var nearestThreatDist = Float.MAX_VALUE

                        for (p in projectiles) {
                            if (!p.isPlayer && p.alive) {
                                val dx = playerX - p.x
                                val dy = playerY - p.y
                                val dist = hypot(dx, dy)
                                val dot = dx * p.vx + dy * p.vy
                                if (dist < dangerRadius && dot > 0f && dist < nearestThreatDist) {
                                    nearestThreatDist = dist
                                    incomingThreat = p
                                }
                            }
                        }

                        if (incomingThreat != null) {
                            val projAng = atan2(incomingThreat.vy, incomingThreat.vx)
                            val dodgeAng = when (state.tcDodgeDirection) {
                                DodgeDirectionMode.SMART_AUTO -> {
                                    val optA = projAng + (PI / 2.0).toFloat()
                                    val optB = projAng - (PI / 2.0).toFloat()
                                    val ax = playerX + cos(optA) * 70f
                                    val ay = playerY + sin(optA) * 70f
                                    val aInside = ax in pad..(w - pad) && ay in pad..(h - pad)
                                    if (aInside) optA else optB
                                }
                                DodgeDirectionMode.PERPENDICULAR -> projAng + (PI / 2.0).toFloat()
                                DodgeDirectionMode.STRAFE_LEFT -> projAng - (PI / 2.0).toFloat()
                                DodgeDirectionMode.STRAFE_RIGHT -> projAng + (PI / 2.0).toFloat()
                                DodgeDirectionMode.BACKSTEP -> projAng
                            }
                            dodgeVecX = cos(dodgeAng)
                            dodgeVecY = sin(dodgeAng)
                            dodgeActiveUntilMs = nowMs + 190L
                            lastAutoDodgeAtMs = nowMs
                            dodgesDone++
                        }
                    }

                    if (nowMs < dodgeActiveUntilMs) {
                        val dodgeStep = 280f * dt
                        playerX = (playerX + dodgeVecX * dodgeStep).coerceIn(pad, w - pad)
                        playerY = (playerY + dodgeVecY * dodgeStep).coerceIn(pad, h - pad)
                    }

                    // 3. Target Selection inside Aim Radius & FOV
                    val halfFovRad = Math.toRadians((state.tcAimFovDeg / 2.0)).toFloat()
                    val aimRadius = state.tcAimRadiusPx.toFloat()
                    var chosenBot: ArenaBot? = null
                    var bestScore = Float.MAX_VALUE

                    for (bot in bots) {
                        val dist = hypot(bot.x - playerX, bot.y - playerY)
                        if (dist > aimRadius) continue
                        val targetAng = atan2(bot.y - playerY, bot.x - playerX)
                        val angDiff = abs(normalizeAngle(targetAng - aimAngleRad))
                        if (angDiff > halfFovRad) continue

                        val score = when (state.tcTargetSelection) {
                            TargetSelectionMode.CLOSEST_CROSSHAIR -> angDiff
                            TargetSelectionMode.LOWEST_HP -> bot.hp
                            TargetSelectionMode.NEAREST_DISTANCE -> dist
                        }
                        if (score < bestScore) {
                            bestScore = score
                            chosenBot = bot
                        }
                    }

                    lockedTargetId = chosenBot?.id ?: -1

                    // 4. AUTO AIM Smooth Tracking
                    if (state.tcAutoAimEnabled && chosenBot != null) {
                        val targetAng = atan2(chosenBot.y - playerY, chosenBot.x - playerX)
                        val deltaAng = normalizeAngle(targetAng - aimAngleRad)
                        val effectiveSpeed = (0.18f + state.tcAimSpeed * 0.82f) * (1.08f - state.tcAimSmoothness * 0.85f)
                        val maxStep = (effectiveSpeed * 8.5f * dt).coerceIn(0.02f, 0.55f)
                        aimAngleRad = if (abs(deltaAng) <= maxStep) {
                            targetAng
                        } else {
                            normalizeAngle(aimAngleRad + if (deltaAng > 0f) maxStep else -maxStep)
                        }
                    }

                    // 5. TRIGGER BOT Alignment Check & Auto-Shot
                    var reticleOnTarget = false
                    val tolRad = 0.06f + (state.tcTriggerSensitivity * 0.24f)
                    for (bot in bots) {
                        val dist = hypot(bot.x - playerX, bot.y - playerY)
                        if (dist <= aimRadius + 30f) {
                            val ang = atan2(bot.y - playerY, bot.x - playerX)
                            if (abs(normalizeAngle(ang - aimAngleRad)) <= tolRad) {
                                reticleOnTarget = true
                                break
                            }
                        }
                    }

                    if (state.tcTriggerBotEnabled && reticleOnTarget) {
                        if (triggerAlignedSinceMs == 0L) {
                            triggerAlignedSinceMs = nowMs
                        }
                        val heldMs = nowMs - triggerAlignedSinceMs
                        if (heldMs >= state.tcTriggerDelayMs.toLong() && nowMs - lastPlayerFireAtMs >= 260L) {
                            lastPlayerFireAtMs = nowMs
                            shotsFired++
                            val shotSpeed = 520f
                            projectiles.add(
                                ArenaProjectile(
                                    isPlayer = true,
                                    x = playerX + cos(aimAngleRad) * 20f,
                                    y = playerY + sin(aimAngleRad) * 20f,
                                    vx = cos(aimAngleRad) * shotSpeed,
                                    vy = sin(aimAngleRad) * shotSpeed
                                )
                            )
                        }
                    } else {
                        triggerAlignedSinceMs = 0L
                    }

                    // 6. Update Projectiles & Hits
                    val iter = projectiles.listIterator()
                    while (iter.hasNext()) {
                        val p = iter.next()
                        p.x += p.vx * dt
                        p.y += p.vy * dt
                        if (p.x < 0f || p.x > w || p.y < 0f || p.y > h) {
                            iter.remove()
                            continue
                        }
                        if (p.isPlayer) {
                            var hit = false
                            for (bot in bots) {
                                if (hypot(p.x - bot.x, p.y - bot.y) <= 24f) {
                                    bot.hp -= 35f
                                    hitsLanded++
                                    if (bot.hp <= 0f) {
                                        botsEliminated++
                                        respawnArenaBot(bot, w, h)
                                    }
                                    hit = true
                                    break
                                }
                            }
                            if (hit) iter.remove()
                        } else {
                            if (hypot(p.x - playerX, p.y - playerY) <= 18f) {
                                iter.remove()
                            }
                        }
                    }
                }
                frameTicker = ns
            }
        }
    }

    val aimStatusColor by animateColorAsState(
        targetValue = if (state.tcAutoAimEnabled) redAccent else AsxarColors.TextMuted,
        animationSpec = tween(160),
        label = "tcAimColor"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsxarScreenHeader(
            title = "TRAINING MODE",
            subtitle = "Demo Arena Only · Не влияет на настоящую Brawl Stars · ${state.tcActivePresetName}",
            onBack = onBack
        )

        AsxarCard(borderColor = redAccent.copy(alpha = 0.55f)) {
            Text(
                text = "TRAINING MODE ONLY (ДЕМО-РЕЖИМ)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = redAccent
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Auto Aim, Trigger Bot, Auto Dodge и ESP работают только внутри этой тренировочной арены. Для настоящей Brawl Stars используйте HUD-оверлей, Force 120 FPS и MediaProjection Screen Detection.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // Status Telemetry Strip
        AsxarCard(borderColor = purpleAccent.copy(alpha = 0.55f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ArenaStatCell("AUTO AIM", if (state.tcAutoAimEnabled) "ON" else "OFF", aimStatusColor)
                ArenaStatCell("TRIGGER", if (state.tcTriggerBotEnabled) "ON" else "OFF", if (state.tcTriggerBotEnabled) purpleAccent else AsxarColors.TextMuted)
                ArenaStatCell("DODGE", if (state.tcAutoDodgeEnabled) "ON" else "OFF", if (state.tcAutoDodgeEnabled) AsxarColors.NeonEmerald else AsxarColors.TextMuted)
                ArenaStatCell("ESP", if (state.tcEspEnabled) "ON" else "OFF", if (state.tcEspEnabled) redAccent else AsxarColors.TextMuted)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ArenaStatCell("Shots / Hits", "$shotsFired / $hitsLanded", AsxarColors.TextPrimary)
                ArenaStatCell("Elims", "$botsEliminated", redAccent)
                ArenaStatCell("Auto Dodges", "$dodgesDone", purpleAccent)
                ArenaStatCell("Locked", if (lockedTargetId > 0) "BOT-$lockedTargetId" else "NONE", if (lockedTargetId > 0) redAccent else AsxarColors.TextMuted)
            }
        }

        // Interactive Test Arena Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF05060C))
                .border(
                    width = 1.5.dp,
                    brush = Brush.horizontalGradient(listOf(redAccent, purpleAccent)),
                    shape = RoundedCornerShape(16.dp)
                )
                .onSizeChanged { newSize ->
                    arenaSize = newSize
                    if (newSize.width > 0 && newSize.height > 0 && frameTicker == 0L) {
                        playerX = newSize.width / 2f
                        playerY = newSize.height * 0.72f
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        playerX = (playerX + dragAmount.x).coerceIn(32f, arenaSize.width - 32f)
                        playerY = (playerY + dragAmount.y).coerceIn(32f, arenaSize.height - 32f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTicker

                // Grid lines
                val gridStep = 46f
                var gx = gridStep
                while (gx < size.width) {
                    drawLine(purpleAccent.copy(alpha = 0.08f), Offset(gx, 0f), Offset(gx, size.height), 1f)
                    gx += gridStep
                }
                var gy = gridStep
                while (gy < size.height) {
                    drawLine(redAccent.copy(alpha = 0.07f), Offset(0f, gy), Offset(size.width, gy), 1f)
                    gy += gridStep
                }

                // Aim Radius circle
                val aimR = state.tcAimRadiusPx.toFloat()
                drawCircle(
                    color = purpleAccent.copy(alpha = 0.35f),
                    radius = aimR,
                    center = Offset(playerX, playerY),
                    style = Stroke(
                        width = 1.8f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                )

                // FOV Cone Sector
                val halfFov = Math.toRadians(state.tcAimFovDeg / 2.0).toFloat()
                val leftRay = aimAngleRad - halfFov
                val rightRay = aimAngleRad + halfFov
                drawLine(
                    color = redAccent.copy(alpha = 0.48f),
                    start = Offset(playerX, playerY),
                    end = Offset(playerX + cos(leftRay) * aimR, playerY + sin(leftRay) * aimR),
                    strokeWidth = 1.6f
                )
                drawLine(
                    color = redAccent.copy(alpha = 0.48f),
                    start = Offset(playerX, playerY),
                    end = Offset(playerX + cos(rightRay) * aimR, playerY + sin(rightRay) * aimR),
                    strokeWidth = 1.6f
                )

                // Current Player Aim Vector
                drawLine(
                    color = if (lockedTargetId > 0) redAccent else purpleAccent.copy(alpha = 0.75f),
                    start = Offset(playerX, playerY),
                    end = Offset(playerX + cos(aimAngleRad) * (aimR * 0.85f), playerY + sin(aimAngleRad) * (aimR * 0.85f)),
                    strokeWidth = 2.4f
                )

                // Auto Dodge active evasion vector
                if (SystemClock.elapsedRealtime() < dodgeActiveUntilMs) {
                    drawLine(
                        color = AsxarColors.NeonEmerald,
                        start = Offset(playerX, playerY),
                        end = Offset(playerX + dodgeVecX * 56f, playerY + dodgeVecY * 56f),
                        strokeWidth = 4f
                    )
                }

                // Projectiles
                for (p in projectiles) {
                    val col = if (p.isPlayer) purpleAccent else redAccent
                    drawCircle(col.copy(alpha = 0.32f), radius = 10f, center = Offset(p.x, p.y))
                    drawCircle(col, radius = 5.5f, center = Offset(p.x, p.y))
                }

                // Player Unit
                drawCircle(purpleAccent.copy(alpha = 0.25f), radius = 24f, center = Offset(playerX, playerY))
                drawCircle(purpleAccent, radius = 14f, center = Offset(playerX, playerY))
                drawCircle(Color.White, radius = 5f, center = Offset(playerX, playerY))

                // Bots & ESP Layer
                for (bot in bots) {
                    val isLocked = bot.id == lockedTargetId
                    val boxColor = if (isLocked) redAccent else purpleAccent

                    drawCircle(redAccent.copy(alpha = 0.2f), radius = 22f, center = Offset(bot.x, bot.y))
                    drawCircle(redAccent, radius = 14f, center = Offset(bot.x, bot.y))

                    if (state.tcEspEnabled) {
                        if (state.tcEspShowBoxes) {
                            val half = 24f
                            val l = bot.x - half
                            val t = bot.y - half
                            val r = bot.x + half
                            val b = bot.y + half
                            val corner = 11f
                            val sw = if (isLocked) 3.2f else 2.2f
                            // Corner ESP Brackets
                            drawLine(boxColor, Offset(l, t), Offset(l + corner, t), sw)
                            drawLine(boxColor, Offset(l, t), Offset(l, t + corner), sw)
                            drawLine(boxColor, Offset(r, t), Offset(r - corner, t), sw)
                            drawLine(boxColor, Offset(r, t), Offset(r, t + corner), sw)
                            drawLine(boxColor, Offset(l, b), Offset(l + corner, b), sw)
                            drawLine(boxColor, Offset(l, b), Offset(l, b - corner), sw)
                            drawLine(boxColor, Offset(r, b), Offset(r - corner, b), sw)
                            drawLine(boxColor, Offset(r, b), Offset(r, b - corner), sw)
                        }

                        if (state.tcEspShowHealth) {
                            val barW = 46f
                            val barH = 6f
                            val bx = bot.x - barW / 2f
                            val by = bot.y - 35f
                            val hpFrac = (bot.hp / bot.maxHp).coerceIn(0f, 1f)
                            drawRect(Color(0xFF141824), Offset(bx, by), Size(barW, barH))
                            drawRect(
                                color = if (hpFrac > 0.45f) AsxarColors.NeonEmerald else redAccent,
                                topLeft = Offset(bx, by),
                                size = Size(barW * hpFrac, barH)
                            )
                        }

                        if (state.tcEspShowDistance) {
                            val distM = hypot(bot.x - playerX, bot.y - playerY) / 22f
                            val label = "B${bot.id} · ${String.format(java.util.Locale.US, "%.1fm", distM)}"
                            drawContext.canvas.nativeCanvas.drawText(label, bot.x - 36f, bot.y + 42f, labelPaint)
                        }
                    }
                }
            }

            // Arena quick overlay controls
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DRAG TO MOVE · ${if (simRunning) "SIM LIVE" else "PAUSED"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = purpleAccent
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallArenaButton(
                        label = if (simRunning) "Pause" else "Start",
                        accent = redAccent,
                        onClick = { simRunning = !simRunning }
                    )
                    SmallArenaButton(
                        label = "Reset",
                        accent = purpleAccent,
                        onClick = { resetArena() }
                    )
                }
            }
        }

        // Control Console Tab Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TrainingTab.entries.forEach { tab ->
                val active = selectedTab == tab
                val tabColor = if (tab.ordinal % 2 == 0) redAccent else purpleAccent
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) tabColor.copy(alpha = 0.22f) else AsxarColors.CardSurface)
                        .border(1.dp, if (active) tabColor else AsxarColors.CardBorder, RoundedCornerShape(10.dp))
                        .clickable { selectedTab = tab }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = if (active) tabColor else AsxarColors.TextSecondary
                    )
                }
            }
        }

        when (selectedTab) {
            TrainingTab.AUTO_AIM -> {
                AsxarToggleRow(
                    title = "AUTO AIM",
                    subtitle = "Automatic aiming toward simulated targets inside FOV & Aim Radius",
                    checked = state.tcAutoAimEnabled,
                    accentColor = redAccent,
                    onCheckedChange = { enabled ->
                        prefs.update { it.copy(tcAutoAimEnabled = enabled) }
                    }
                )
                SliderCard(
                    title = "Aim Radius",
                    valueLabel = "${state.tcAimRadiusPx} px",
                    value = state.tcAimRadiusPx.toFloat(),
                    range = 80f..340f,
                    accent = purpleAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcAimRadiusPx = v.roundToInt()) } }
                )
                SliderCard(
                    title = "Aim Speed",
                    valueLabel = "${(state.tcAimSpeed * 100).roundToInt()}%",
                    value = state.tcAimSpeed,
                    range = 0.15f..1.0f,
                    accent = redAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcAimSpeed = v) } }
                )
            }

            TrainingTab.TRIGGER -> {
                AsxarToggleRow(
                    title = "TRIGGER BOT",
                    subtitle = "Automatically fires when a training bot aligns inside reticle",
                    checked = state.tcTriggerBotEnabled,
                    accentColor = purpleAccent,
                    onCheckedChange = { enabled ->
                        prefs.update { it.copy(tcTriggerBotEnabled = enabled) }
                    }
                )
                SliderCard(
                    title = "Trigger Delay",
                    valueLabel = "${state.tcTriggerDelayMs} ms",
                    value = state.tcTriggerDelayMs.toFloat(),
                    range = 0f..350f,
                    accent = redAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcTriggerDelayMs = v.roundToInt()) } }
                )
                SliderCard(
                    title = "Trigger Sensitivity",
                    valueLabel = "${(state.tcTriggerSensitivity * 100).roundToInt()}%",
                    value = state.tcTriggerSensitivity,
                    range = 0.2f..1.0f,
                    accent = purpleAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcTriggerSensitivity = v) } }
                )
            }

            TrainingTab.DODGE -> {
                AsxarToggleRow(
                    title = "AUTO DODGE",
                    subtitle = "Detects incoming enemy projectiles and executes arena evasion",
                    checked = state.tcAutoDodgeEnabled,
                    accentColor = AsxarColors.NeonEmerald,
                    onCheckedChange = { enabled ->
                        prefs.update { it.copy(tcAutoDodgeEnabled = enabled) }
                    }
                )
                AsxarCard(borderColor = purpleAccent.copy(alpha = 0.4f)) {
                    Text(
                        text = "Dodge Direction",
                        style = MaterialTheme.typography.titleMedium,
                        color = AsxarColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DodgeDirectionMode.entries.forEach { dir ->
                            val selected = state.tcDodgeDirection == dir
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) purpleAccent.copy(alpha = 0.24f) else AsxarColors.SurfaceDark)
                                    .border(1.dp, if (selected) purpleAccent else AsxarColors.CardBorder, RoundedCornerShape(8.dp))
                                    .clickable { prefs.update { it.copy(tcDodgeDirection = dir) } }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dir.label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                                    color = if (selected) purpleAccent else AsxarColors.TextSecondary
                                )
                            }
                        }
                    }
                }
                SliderCard(
                    title = "Dodge Reaction",
                    valueLabel = "${state.tcDodgeReactionMs} ms",
                    value = state.tcDodgeReactionMs.toFloat(),
                    range = 40f..350f,
                    accent = redAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcDodgeReactionMs = v.roundToInt()) } }
                )
            }

            TrainingTab.ESP -> {
                AsxarToggleRow(
                    title = "ESP OVERLAY",
                    subtitle = "Master visual overlay for training targets in the arena",
                    checked = state.tcEspEnabled,
                    accentColor = redAccent,
                    onCheckedChange = { enabled -> prefs.update { it.copy(tcEspEnabled = enabled) } }
                )
                AsxarToggleRow(
                    title = "Distance Indicators",
                    subtitle = "Display live meter distance below each training enemy",
                    checked = state.tcEspShowDistance,
                    accentColor = purpleAccent,
                    onCheckedChange = { enabled -> prefs.update { it.copy(tcEspShowDistance = enabled) } }
                )
                AsxarToggleRow(
                    title = "Health Bars",
                    subtitle = "Render dynamic HP progress bars above simulated bots",
                    checked = state.tcEspShowHealth,
                    accentColor = AsxarColors.NeonEmerald,
                    onCheckedChange = { enabled -> prefs.update { it.copy(tcEspShowHealth = enabled) } }
                )
                AsxarToggleRow(
                    title = "Colored Bounding Frames",
                    subtitle = "Draw red/purple tactical corner boxes around enemies",
                    checked = state.tcEspShowBoxes,
                    accentColor = redAccent,
                    onCheckedChange = { enabled -> prefs.update { it.copy(tcEspShowBoxes = enabled) } }
                )
            }

            TrainingTab.SETTINGS -> {
                SliderCard(
                    title = "Aim FOV",
                    valueLabel = "${state.tcAimFovDeg}°",
                    value = state.tcAimFovDeg.toFloat(),
                    range = 30f..180f,
                    accent = redAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcAimFovDeg = v.roundToInt()) } }
                )
                SliderCard(
                    title = "Aim Smoothness",
                    valueLabel = "${(state.tcAimSmoothness * 100).roundToInt()}%",
                    value = state.tcAimSmoothness,
                    range = 0.05f..0.95f,
                    accent = purpleAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcAimSmoothness = v) } }
                )
                SliderCard(
                    title = "Aim Radius",
                    valueLabel = "${state.tcAimRadiusPx} px",
                    value = state.tcAimRadiusPx.toFloat(),
                    range = 80f..340f,
                    accent = redAccent,
                    onValueChange = { v -> prefs.update { it.copy(tcAimRadiusPx = v.roundToInt()) } }
                )
                AsxarCard(borderColor = purpleAccent.copy(alpha = 0.45f)) {
                    Text(
                        text = "Target Selection",
                        style = MaterialTheme.typography.titleMedium,
                        color = AsxarColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TargetSelectionMode.entries.forEach { mode ->
                            val selected = state.tcTargetSelection == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) redAccent.copy(alpha = 0.22f) else AsxarColors.SurfaceDark)
                                    .border(1.dp, if (selected) redAccent else AsxarColors.CardBorder, RoundedCornerShape(8.dp))
                                    .clickable { prefs.update { it.copy(tcTargetSelection = mode) } }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) redAccent else AsxarColors.TextSecondary
                                )
                            }
                        }
                    }
                }

                // Save & Load Configurations
                @Suppress("UNUSED_VARIABLE")
                val refreshTrigger = presetRefreshKey
                AsxarCard(borderColor = redAccent.copy(alpha = 0.45f)) {
                    Text(
                        text = "Config Profiles · Active: ${state.tcActivePresetName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = AsxarColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customPresetName,
                        onValueChange = { customPresetName = it },
                        placeholder = { Text("Optional preset name", color = AsxarColors.TextMuted, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = purpleAccent,
                            unfocusedBorderColor = AsxarColors.CardBorder,
                            focusedTextColor = AsxarColors.TextPrimary,
                            unfocusedTextColor = AsxarColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    listOf(1, 2, 3).forEach { slot ->
                        val slotTitle = prefs.getPresetDisplayName(slot)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Slot $slot · $slotTitle",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AsxarColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SmallArenaButton(
                                    label = "Save",
                                    accent = redAccent,
                                    onClick = {
                                        prefs.saveTrainingPreset(slot, customPresetName.ifBlank { null })
                                        customPresetName = ""
                                        presetRefreshKey++
                                    }
                                )
                                SmallArenaButton(
                                    label = "Load",
                                    accent = purpleAccent,
                                    onClick = { prefs.loadTrainingPreset(slot) }
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SmallArenaButton(
                        label = "Reset Defaults",
                        accent = AsxarColors.TextSecondary,
                        onClick = { prefs.resetTrainingDefaults() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArenaStatCell(label: String, value: String, color: Color) {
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

@Composable
private fun SmallArenaButton(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = accent
        )
    }
}

@Composable
private fun SliderCard(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    AsxarCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = AsxarColors.TextPrimary
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = accent
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = AsxarColors.SurfaceDark
            )
        )
    }
}
