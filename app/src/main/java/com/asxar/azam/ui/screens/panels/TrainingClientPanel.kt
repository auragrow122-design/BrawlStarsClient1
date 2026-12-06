package com.asxar.azam.ui.screens.panels

import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asxar.azam.data.AppPreferences
import com.asxar.azam.data.ArenaWorldTheme
import com.asxar.azam.data.AsxarState
import com.asxar.azam.data.DodgeDirectionMode
import com.asxar.azam.data.PlayerSkinStyle
import com.asxar.azam.data.TargetSelectionMode
import com.asxar.azam.ui.components.AsxarCard
import com.asxar.azam.ui.components.AsxarScreenHeader
import com.asxar.azam.ui.components.AsxarToggleRow
import com.asxar.azam.ui.theme.AsxarColors
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class ModMenuTab(val label: String) {
    COMBAT("Combat"),
    VISUALS("Visuals"),
    CUSTOM("Custom"),
    MISC("Misc"),
    AIM_CFG("Aim & Cfg")
}

private data class ArenaBot(
    val id: Int,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var hp: Float = 100f,
    val maxHp: Float = 100f,
    var ammo: Int = 3,
    var nextReloadAtMs: Long = 0L,
    var nextFireAtMs: Long = 0L,
    var respawnAtMs: Long = 0L
)

private data class ArenaProjectile(
    val isPlayer: Boolean,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val damage: Float = 35f,
    val isSuper: Boolean = false
)

private data class DamageStamp(val timeMs: Long, val amount: Float)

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
    val mod = state.modMenu
    val latestState by rememberUpdatedState(state)
    val latestMod by rememberUpdatedState(mod)

    var selectedTab by remember { mutableStateOf(ModMenuTab.COMBAT) }
    var simRunning by remember { mutableStateOf(true) }
    var arenaSize by remember { mutableStateOf(IntSize(680, 500)) }
    var frameTicker by remember { mutableLongStateOf(0L) }

    // Player & Special Meters
    var playerX by remember { mutableFloatStateOf(340f) }
    var playerY by remember { mutableFloatStateOf(360f) }
    var aimAngleRad by remember { mutableFloatStateOf((-PI / 2.0).toFloat()) }
    var lockedTargetId by remember { mutableIntStateOf(-1) }
    var superCharge by remember { mutableFloatStateOf(0f) }
    var hyperCharge by remember { mutableFloatStateOf(0f) }
    var hyperActiveUntilMs by remember { mutableLongStateOf(0L) }
    var killAuraFlashUntilMs by remember { mutableLongStateOf(0L) }

    // Teammate & Brawl Ball Simulation
    var allyX by remember { mutableFloatStateOf(210f) }
    var allyY by remember { mutableFloatStateOf(340f) }
    var allyVx by remember { mutableFloatStateOf(78f) }
    var allyVy by remember { mutableFloatStateOf(-48f) }
    var allyHp by remember { mutableFloatStateOf(100f) }

    var ballX by remember { mutableFloatStateOf(340f) }
    var ballY by remember { mutableFloatStateOf(260f) }
    var ballVx by remember { mutableFloatStateOf(40f) }
    var ballVy by remember { mutableFloatStateOf(-30f) }

    // Dodge & Timers
    var dodgeActiveUntilMs by remember { mutableLongStateOf(0L) }
    var dodgeVecX by remember { mutableFloatStateOf(0f) }
    var dodgeVecY by remember { mutableFloatStateOf(0f) }
    var triggerAlignedSinceMs by remember { mutableLongStateOf(0L) }
    var lastPlayerFireAtMs by remember { mutableLongStateOf(0L) }
    var lastAutoDodgeAtMs by remember { mutableLongStateOf(0L) }
    var lastKillAuraAtMs by remember { mutableLongStateOf(0L) }
    var lastMortisAtMs by remember { mutableLongStateOf(0L) }

    // Stats & Telemetry
    var measuredFps by remember { mutableIntStateOf(60) }
    var loopMs by remember { mutableIntStateOf(6) }
    var currentDps by remember { mutableIntStateOf(0) }
    var shotsFired by remember { mutableIntStateOf(0) }
    var hitsLanded by remember { mutableIntStateOf(0) }
    var dodgesDone by remember { mutableIntStateOf(0) }
    var botsEliminated by remember { mutableIntStateOf(0) }
    var farmCoins by remember { mutableIntStateOf(0) }
    var goalsScored by remember { mutableIntStateOf(0) }

    var customPresetName by remember { mutableStateOf("") }
    var presetRefreshKey by remember { mutableIntStateOf(0) }

    val bots = remember {
        mutableStateListOf(
            ArenaBot(1, 150f, 110f, 120f, 65f, 100f),
            ArenaBot(2, 510f, 130f, -110f, 75f, 85f),
            ArenaBot(3, 330f, 88f, 95f, -80f, 70f)
        )
    }
    val projectiles = remember { mutableStateListOf<ArenaProjectile>() }
    val damageHistory = remember { mutableStateListOf<DamageStamp>() }

    val toneGen = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 42) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose { runCatching { toneGen?.release() } }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 23f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            color = android.graphics.Color.parseColor("#F1F5F9")
        }
    }
    val nickPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            color = android.graphics.Color.parseColor("#FFFFFF")
            textAlign = Paint.Align.CENTER
        }
    }

    fun playHitCue() {
        if (latestMod.hitSound) {
            runCatching { toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 28) }
        }
    }

    fun respawnBotNow(bot: ArenaBot, w: Float, h: Float) {
        val margin = 44f
        val safeW = w.coerceAtLeast(240f)
        val safeH = h.coerceAtLeast(220f)
        bot.x = margin + Random.nextFloat() * (safeW - margin * 2f).coerceAtLeast(40f)
        bot.y = margin + Random.nextFloat() * (safeH * 0.42f).coerceAtLeast(40f)
        val speed = 105f + Random.nextFloat() * 70f
        val ang = Random.nextFloat() * (2f * PI.toFloat())
        bot.vx = cos(ang) * speed
        bot.vy = sin(ang) * speed
        bot.hp = bot.maxHp
        bot.ammo = 3
        bot.respawnAtMs = 0L
        bot.nextFireAtMs = SystemClock.elapsedRealtime() + 800L + Random.nextLong(800L)
    }

    fun resetArena() {
        val w = arenaSize.width.toFloat().coerceAtLeast(320f)
        val h = arenaSize.height.toFloat().coerceAtLeast(260f)
        playerX = w / 2f
        playerY = h * 0.74f
        allyX = w * 0.25f
        allyY = h * 0.72f
        allyHp = 100f
        ballX = w / 2f
        ballY = h * 0.56f
        ballVx = 35f
        ballVy = -20f
        aimAngleRad = (-PI / 2.0).toFloat()
        superCharge = 0f
        hyperCharge = 0f
        hyperActiveUntilMs = 0L
        projectiles.clear()
        damageHistory.clear()
        bots.forEachIndexed { idx, b ->
            b.x = (w * (0.22f + idx * 0.28f)).coerceIn(44f, w - 44f)
            b.y = (h * (0.18f + (idx % 2) * 0.12f)).coerceIn(44f, h * 0.48f)
            b.hp = b.maxHp
            b.ammo = 3
            b.respawnAtMs = 0L
            b.nextFireAtMs = SystemClock.elapsedRealtime() + 700L + idx * 450L
        }
        shotsFired = 0
        hitsLanded = 0
        dodgesDone = 0
        botsEliminated = 0
        farmCoins = 0
        goalsScored = 0
        currentDps = 0
    }

    LaunchedEffect(simRunning) {
        var lastNs = 0L
        var fpsWindowStart = 0L
        var fpsFrames = 0

        while (isActive) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNs = ns

                fpsFrames++
                if (fpsWindowStart == 0L) fpsWindowStart = ns
                if (ns - fpsWindowStart >= 500_000_000L) {
                    measuredFps = ((fpsFrames * 1_000_000_000L) / (ns - fpsWindowStart)).toInt().coerceAtLeast(1)
                    fpsFrames = 0
                    fpsWindowStart = ns
                }

                if (simRunning) {
                    val sNow = latestState
                    val mNow = latestMod
                    val nowMs = SystemClock.elapsedRealtime()
                    loopMs = (dt * 1000f).roundToInt().coerceIn(3, 33)
                    val w = arenaSize.width.toFloat().coerceAtLeast(280f)
                    val h = arenaSize.height.toFloat().coerceAtLeast(240f)
                    val pad = 32f
                    val hyperActive = nowMs < hyperActiveUntilMs
                    val dmgMult = if (hyperActive) 1.45f else 1.0f

                    // Update AI Teammate Bot
                    allyX += allyVx * dt
                    allyY += allyVy * dt
                    if (allyX < pad) { allyX = pad; allyVx = abs(allyVx) }
                    if (allyX > w - pad) { allyX = w - pad; allyVx = -abs(allyVx) }
                    if (allyY < h * 0.52f) { allyY = h * 0.52f; allyVy = abs(allyVy) }
                    if (allyY > h - pad) { allyY = h - pad; allyVy = -abs(allyVy) }
                    allyHp = (allyHp + 2f * dt).coerceAtMost(100f)

                    // Update Bots (alive vs respawning)
                    for (bot in bots) {
                        if (bot.respawnAtMs > 0L) {
                            if (nowMs >= bot.respawnAtMs) {
                                respawnBotNow(bot, w, h)
                            }
                            continue
                        }

                        bot.x += bot.vx * dt
                        bot.y += bot.vy * dt
                        if (bot.x < pad) { bot.x = pad; bot.vx = abs(bot.vx) }
                        if (bot.x > w - pad) { bot.x = w - pad; bot.vx = -abs(bot.vx) }
                        if (bot.y < pad) { bot.y = pad; bot.vy = abs(bot.vy) }
                        if (bot.y > h * 0.52f) { bot.y = h * 0.52f; bot.vy = -abs(bot.vy) }

                        if (bot.ammo < 3 && nowMs >= bot.nextReloadAtMs) {
                            bot.ammo++
                            bot.nextReloadAtMs = nowMs + 1150L
                        }

                        if (bot.ammo > 0 && nowMs >= bot.nextFireAtMs) {
                            bot.ammo--
                            bot.nextFireAtMs = nowMs + 1250L + Random.nextLong(900L)
                            if (bot.nextReloadAtMs < nowMs) bot.nextReloadAtMs = nowMs + 1150L
                            val ang = atan2(playerY - bot.y, playerX - bot.x)
                            projectiles.add(
                                ArenaProjectile(
                                    isPlayer = false,
                                    x = bot.x,
                                    y = bot.y,
                                    vx = cos(ang) * 265f,
                                    vy = sin(ang) * 265f
                                )
                            )
                        }
                    }

                    // Misc: Auto Spin / Anti AFK / Follow Ally / Auto Farm / Auto Goal movement
                    if (mNow.autoSpin) {
                        aimAngleRad = normalizeAngle(aimAngleRad + 7.5f * dt)
                    }
                    if (mNow.antiAfk) {
                        playerX += cos(nowMs / 320f) * 24f * dt
                    }
                    if (mNow.followAlly) {
                        val dx = (allyX - 38f) - playerX
                        val dy = allyY - playerY
                        val d = hypot(dx, dy)
                        if (d > 24f) {
                            playerX += (dx / d) * 145f * dt
                            playerY += (dy / d) * 145f * dt
                        }
                    }

                    // Brawl Ball & Auto Goal Physics
                    if (mNow.autoGoal || mNow.ballTrajectory) {
                        ballX += ballVx * dt
                        ballY += ballVy * dt
                        ballVx *= (1f - 1.1f * dt).coerceAtLeast(0.5f)
                        ballVy *= (1f - 1.1f * dt).coerceAtLeast(0.5f)
                        if (ballX < pad) { ballX = pad; ballVx = abs(ballVx) }
                        if (ballX > w - pad) { ballX = w - pad; ballVx = -abs(ballVx) }
                        if (ballY < 26f) {
                            // Top Goal Zone check
                            if (ballX in (w * 0.36f)..(w * 0.64f)) {
                                goalsScored++
                                ballX = w / 2f
                                ballY = h * 0.56f
                                ballVx = (Random.nextFloat() - 0.5f) * 90f
                                ballVy = 40f
                            } else {
                                ballY = 26f
                                ballVy = abs(ballVy)
                            }
                        }
                        if (ballY > h - pad) { ballY = h - pad; ballVy = -abs(ballVy) }

                        if (mNow.autoGoal) {
                            val dBall = hypot(ballX - playerX, ballY - playerY)
                            if (dBall > 22f) {
                                playerX += ((ballX - playerX) / dBall) * 185f * dt
                                playerY += ((ballY - playerY) / dBall) * 185f * dt
                            } else {
                                val goalAng = atan2(16f - ballY, (w / 2f) - ballX)
                                ballVx = cos(goalAng) * 340f
                                ballVy = sin(goalAng) * 340f
                            }
                        }
                    }

                    // Combat: Auto Farm roam
                    val aliveBots = bots.filter { it.respawnAtMs == 0L }
                    if (mNow.autoFarm && aliveBots.isNotEmpty() && !mNow.autoGoal) {
                        val closest = aliveBots.minByOrNull { hypot(it.x - playerX, it.y - playerY) }
                        if (closest != null) {
                            val dx = closest.x - playerX
                            val dy = closest.y - playerY
                            val dist = hypot(dx, dy)
                            if (dist > 130f) {
                                val moveSpd = if (hyperActive) 210f else 155f
                                playerX += (dx / dist) * moveSpd * dt
                                playerY += (dy / dist) * moveSpd * dt
                            }
                        }
                    }

                    // Combat: Auto Dodge
                    if (mNow.autoDodge && nowMs - lastAutoDodgeAtMs >= sNow.tcDodgeReactionMs.toLong() + 170L) {
                        val dangerRadius = 64f + ((360 - sNow.tcDodgeReactionMs).coerceAtLeast(20) * 0.35f)
                        var threat: ArenaProjectile? = null
                        var nearestDist = Float.MAX_VALUE
                        for (p in projectiles) {
                            if (!p.isPlayer) {
                                val dx = playerX - p.x
                                val dy = playerY - p.y
                                val dist = hypot(dx, dy)
                                val dot = dx * p.vx + dy * p.vy
                                if (dist < dangerRadius && dot > 0f && dist < nearestDist) {
                                    nearestDist = dist
                                    threat = p
                                }
                            }
                        }
                        if (threat != null) {
                            val pAng = atan2(threat.vy, threat.vx)
                            val dAng = when (sNow.tcDodgeDirection) {
                                DodgeDirectionMode.SMART_AUTO -> {
                                    val optA = pAng + (PI / 2.0).toFloat()
                                    val optB = pAng - (PI / 2.0).toFloat()
                                    val ax = playerX + cos(optA) * 70f
                                    val ay = playerY + sin(optA) * 70f
                                    if (ax in pad..(w - pad) && ay in pad..(h - pad)) optA else optB
                                }
                                DodgeDirectionMode.PERPENDICULAR -> pAng + (PI / 2.0).toFloat()
                                DodgeDirectionMode.STRAFE_LEFT -> pAng - (PI / 2.0).toFloat()
                                DodgeDirectionMode.STRAFE_RIGHT -> pAng + (PI / 2.0).toFloat()
                                DodgeDirectionMode.BACKSTEP -> pAng
                            }
                            dodgeVecX = cos(dAng)
                            dodgeVecY = sin(dAng)
                            dodgeActiveUntilMs = nowMs + 190L
                            lastAutoDodgeAtMs = nowMs
                            dodgesDone++
                        }
                    }

                    if (nowMs < dodgeActiveUntilMs) {
                        val dodgeSpd = if (hyperActive) 340f else 280f
                        playerX += dodgeVecX * dodgeSpd * dt
                        playerY += dodgeVecY * dodgeSpd * dt
                    }

                    // Combat: Mortis Chain quick dash toward low HP bot
                    if (mNow.mortisChain && aliveBots.isNotEmpty() && nowMs - lastMortisAtMs >= 950L) {
                        val lowBot = aliveBots.minByOrNull { it.hp }
                        if (lowBot != null) {
                            val d = hypot(lowBot.x - playerX, lowBot.y - playerY)
                            if (d in 35f..210f) {
                                val ang = atan2(lowBot.y - playerY, lowBot.x - playerX)
                                playerX += cos(ang) * 58f
                                playerY += sin(ang) * 58f
                                lastMortisAtMs = nowMs
                            }
                        }
                    }

                    playerX = playerX.coerceIn(pad, w - pad)
                    playerY = playerY.coerceIn(pad, h - pad)

                    // Target Selection
                    val halfFov = Math.toRadians(sNow.tcAimFovDeg / 2.0).toFloat()
                    val aimRadius = sNow.tcAimRadiusPx.toFloat()
                    var chosenBot: ArenaBot? = null
                    var bestScore = Float.MAX_VALUE

                    for (bot in aliveBots) {
                        val dist = hypot(bot.x - playerX, bot.y - playerY)
                        if (dist > aimRadius) continue
                        val tAng = atan2(bot.y - playerY, bot.x - playerX)
                        val angDiff = abs(normalizeAngle(tAng - aimAngleRad))
                        if (!mNow.aimBot && angDiff > halfFov) continue

                        val score = when (sNow.tcTargetSelection) {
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

                    // AimBot (snappy) vs Aim Assist (smooth)
                    if (chosenBot != null && (mNow.aimBot || mNow.aimAssist)) {
                        val targetAng = atan2(chosenBot.y - playerY, chosenBot.x - playerX)
                        if (mNow.aimBot) {
                            aimAngleRad = targetAng
                        } else {
                            val deltaAng = normalizeAngle(targetAng - aimAngleRad)
                            val eff = (0.18f + sNow.tcAimSpeed * 0.82f) * (1.08f - sNow.tcAimSmoothness * 0.85f)
                            val maxStep = (eff * 8.5f * dt).coerceIn(0.02f, 0.55f)
                            aimAngleRad = if (abs(deltaAng) <= maxStep) targetAng else normalizeAngle(aimAngleRad + if (deltaAng > 0f) maxStep else -maxStep)
                        }
                    }

                    // Kill Aura melee burst
                    if (mNow.killAura && nowMs - lastKillAuraAtMs >= 520L) {
                        var hitAny = false
                        for (bot in aliveBots) {
                            if (hypot(bot.x - playerX, bot.y - playerY) <= 78f) {
                                val dmg = 28f * dmgMult
                                bot.hp -= dmg
                                damageHistory.add(DamageStamp(nowMs, dmg))
                                hitsLanded++
                                hitAny = true
                                if (bot.hp <= 0f) {
                                    botsEliminated++
                                    farmCoins += 15
                                    bot.respawnAtMs = if (mNow.respawnTimer) nowMs + 1800L else nowMs + 100L
                                }
                            }
                        }
                        if (hitAny) {
                            lastKillAuraAtMs = nowMs
                            killAuraFlashUntilMs = nowMs + 180L
                            playHitCue()
                        }
                    }

                    // Auto Hypercharge Activation
                    if (mNow.autoHypercharge && hyperCharge >= 100f) {
                        hyperCharge = 0f
                        hyperActiveUntilMs = nowMs + 4200L
                    }

                    // Auto Super Activation (3-shot wave)
                    if (mNow.autoSuper && superCharge >= 100f && chosenBot != null) {
                        superCharge = 0f
                        val baseAng = atan2(chosenBot.y - playerY, chosenBot.x - playerX)
                        for (spread in listOf(-0.22f, 0f, 0.22f)) {
                            val a = baseAng + spread
                            projectiles.add(
                                ArenaProjectile(
                                    isPlayer = true,
                                    x = playerX + cos(a) * 20f,
                                    y = playerY + sin(a) * 20f,
                                    vx = cos(a) * 580f,
                                    vy = sin(a) * 580f,
                                    damage = 48f * dmgMult,
                                    isSuper = true
                                )
                            )
                        }
                        shotsFired += 3
                    }

                    // Trigger Bot & Auto Attack
                    var aligned = false
                    val tolRad = 0.06f + (sNow.tcTriggerSensitivity * 0.24f)
                    for (bot in aliveBots) {
                        val dist = hypot(bot.x - playerX, bot.y - playerY)
                        if (dist <= aimRadius + 30f) {
                            val ang = atan2(bot.y - playerY, bot.x - playerX)
                            if (abs(normalizeAngle(ang - aimAngleRad)) <= tolRad) {
                                aligned = true
                                break
                            }
                        }
                    }

                    if (mNow.triggerBot && aligned) {
                        if (triggerAlignedSinceMs == 0L) triggerAlignedSinceMs = nowMs
                        val held = nowMs - triggerAlignedSinceMs
                        if (held >= sNow.tcTriggerDelayMs.toLong() && nowMs - lastPlayerFireAtMs >= 250L) {
                            lastPlayerFireAtMs = nowMs
                            shotsFired++
                            projectiles.add(
                                ArenaProjectile(
                                    isPlayer = true,
                                    x = playerX + cos(aimAngleRad) * 20f,
                                    y = playerY + sin(aimAngleRad) * 20f,
                                    vx = cos(aimAngleRad) * 530f,
                                    vy = sin(aimAngleRad) * 530f,
                                    damage = 35f * dmgMult
                                )
                            )
                        }
                    } else if (mNow.autoAttack && chosenBot != null && nowMs - lastPlayerFireAtMs >= 320L) {
                        lastPlayerFireAtMs = nowMs
                        shotsFired++
                        val a = atan2(chosenBot.y - playerY, chosenBot.x - playerX)
                        projectiles.add(
                            ArenaProjectile(
                                isPlayer = true,
                                x = playerX + cos(a) * 20f,
                                y = playerY + sin(a) * 20f,
                                vx = cos(a) * 520f,
                                vy = sin(a) * 520f,
                                damage = 32f * dmgMult
                            )
                        )
                    } else if (!aligned) {
                        triggerAlignedSinceMs = 0L
                    }

                    // Projectiles & Wall / Nani Curve Shot
                    val wallLeft = w * 0.34f
                    val wallRight = w * 0.66f
                    val wallTop = h * 0.43f
                    val wallBottom = h * 0.50f

                    val iter = projectiles.listIterator()
                    while (iter.hasNext()) {
                        val p = iter.next()
                        if (p.isPlayer && (mNow.naniControl || sNow.tcCurveShotEnabled) && aliveBots.isNotEmpty()) {
                            val nearest = aliveBots.minByOrNull { hypot(it.x - p.x, it.y - p.y) }
                            if (nearest != null) {
                                val curAng = atan2(p.vy, p.vx)
                                val wantAng = atan2(nearest.y - p.y, nearest.x - p.x)
                                val steer = normalizeAngle(wantAng - curAng)
                                val nextAng = curAng + steer.coerceIn(-6.2f * dt, 6.2f * dt)
                                val spd = hypot(p.vx, p.vy).coerceAtLeast(460f)
                                p.vx = cos(nextAng) * spd
                                p.vy = sin(nextAng) * spd
                            }
                        }

                        p.x += p.vx * dt
                        p.y += p.vy * dt
                        if (p.x < 0f || p.x > w || p.y < 0f || p.y > h) {
                            iter.remove()
                            continue
                        }

                        if (p.x in wallLeft..wallRight && p.y in wallTop..wallBottom) {
                            if (p.isPlayer && (mNow.naniControl || sNow.tcCurveShotEnabled)) {
                                p.y = if (p.vy < 0f) wallTop - 4f else wallBottom + 4f
                                p.vx = if (p.x < w / 2f) -360f else 360f
                                p.vy = -320f
                            } else {
                                iter.remove()
                                continue
                            }
                        }

                        if (p.isPlayer) {
                            var hit = false
                            for (bot in aliveBots) {
                                if (hypot(p.x - bot.x, p.y - bot.y) <= 24f) {
                                    bot.hp -= p.damage
                                    hitsLanded++
                                    damageHistory.add(DamageStamp(nowMs, p.damage))
                                    superCharge = (superCharge + 26f).coerceAtMost(100f)
                                    hyperCharge = (hyperCharge + 18f).coerceAtMost(100f)
                                    playHitCue()
                                    if (bot.hp <= 0f) {
                                        botsEliminated++
                                        farmCoins += 15
                                        bot.respawnAtMs = if (mNow.respawnTimer) nowMs + 1800L else nowMs + 100L
                                    }
                                    hit = true
                                    break
                                }
                            }
                            if (hit) iter.remove()
                        } else {
                            if (hypot(p.x - allyX, p.y - allyY) <= 18f) {
                                allyHp = (allyHp - 15f).coerceAtLeast(20f)
                                iter.remove()
                            } else if (hypot(p.x - playerX, p.y - playerY) <= 18f) {
                                iter.remove()
                            }
                        }
                    }

                    // Rolling 2-second DPS calculation
                    val cutoff = nowMs - 2000L
                    damageHistory.removeAll { it.timeMs < cutoff }
                    val recentDmg = damageHistory.sumOf { it.amount.toDouble() }
                    currentDps = (recentDmg / 2.0).roundToInt()
                }
                frameTicker = ns
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsxarColors.DeepBlack)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsxarScreenHeader(
            title = "MOD MENU · TRAINING ARENA",
            subtitle = "Combat, Visuals, Custom & Misc · Preset: ${state.tcActivePresetName}",
            onBack = onBack
        )

        AsxarCard(borderColor = redAccent.copy(alpha = 0.5f)) {
            Text(
                text = "HONEST MODE SPLIT",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = redAccent
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Real HUD, FPS Counter и Unlock 120Hz работают на уровне устройства/оверлея. Боевые и визуальные модули (AimBot, Auto Super, ESP, Chams, Auto Goal и др.) работают строго в этой тренировочной арене и не изменяют настоящую Brawl Stars.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                color = AsxarColors.TextSecondary
            )
        }

        // Interactive Training Arena Canvas
        val worldBgColor = Color(mod.worldTheme.bgHex)
        val worldGridColor = Color(mod.worldTheme.gridHex)
        val skinColor = Color(mod.skinStyle.primaryHex)
        val skinGlowColor = Color(mod.skinStyle.glowHex)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(315.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(worldBgColor)
                .border(
                    width = 1.5.dp,
                    brush = Brush.horizontalGradient(listOf(redAccent, purpleAccent)),
                    shape = RoundedCornerShape(16.dp)
                )
                .onSizeChanged { newSize ->
                    arenaSize = newSize
                    if (newSize.width > 0 && newSize.height > 0 && frameTicker == 0L) {
                        playerX = newSize.width / 2f
                        playerY = newSize.height * 0.74f
                        allyX = newSize.width * 0.25f
                        allyY = newSize.height * 0.72f
                        ballX = newSize.width / 2f
                        ballY = newSize.height * 0.56f
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val maxX = (arenaSize.width - 32f).coerceAtLeast(33f)
                        val maxY = (arenaSize.height - 32f).coerceAtLeast(33f)
                        playerX = (playerX + dragAmount.x).coerceIn(32f, maxX)
                        playerY = (playerY + dragAmount.y).coerceIn(32f, maxY)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val ang = atan2(offset.y - playerY, offset.x - playerX)
                        aimAngleRad = ang
                        shotsFired++
                        projectiles.add(
                            ArenaProjectile(
                                isPlayer = true,
                                x = playerX + cos(ang) * 20f,
                                y = playerY + sin(ang) * 20f,
                                vx = cos(ang) * 530f,
                                vy = sin(ang) * 530f
                            )
                        )
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTicker
                val nowMs = SystemClock.elapsedRealtime()
                val camZoom = if (mod.widerCamera) 0.76f else mod.cameraZoom

                withTransform({
                    scale(scaleX = camZoom, scaleY = camZoom, pivot = Offset(size.width / 2f, size.height / 2f))
                }) {
                    // Animated Background GIF-like Plasma Waves
                    if (mod.backgroundGif) {
                        val phase = (nowMs % 4000L) / 4000f
                        val pulseR = 60f + phase * 180f
                        drawCircle(
                            color = skinGlowColor.copy(alpha = (1f - phase) * 0.14f),
                            radius = pulseR,
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            style = Stroke(width = 2.5f)
                        )
                    }

                    // Grid Lines
                    val gridStep = 44f
                    var gx = gridStep
                    while (gx < size.width) {
                        drawLine(worldGridColor.copy(alpha = 0.09f), Offset(gx, 0f), Offset(gx, size.height), 1f)
                        gx += gridStep
                    }
                    var gy = gridStep
                    while (gy < size.height) {
                        drawLine(worldGridColor.copy(alpha = 0.08f), Offset(0f, gy), Offset(size.width, gy), 1f)
                        gy += gridStep
                    }

                    // Brawl Goal Zone (when Auto Goal or Ball Trajectory is active)
                    if (mod.autoGoal || mod.ballTrajectory) {
                        drawRect(
                            color = AsxarColors.NeonEmerald.copy(alpha = 0.15f),
                            topLeft = Offset(size.width * 0.36f, 0f),
                            size = Size(size.width * 0.28f, 24f)
                        )
                        drawRect(
                            color = AsxarColors.NeonEmerald,
                            topLeft = Offset(size.width * 0.36f, 0f),
                            size = Size(size.width * 0.28f, 24f),
                            style = Stroke(width = 2f)
                        )
                    }

                    // Training Wall
                    val wl = size.width * 0.34f
                    val wr = size.width * 0.66f
                    val wt = size.height * 0.43f
                    val wb = size.height * 0.50f
                    drawRect(Color(0xFF1A1F33), Offset(wl, wt), Size(wr - wl, wb - wt))
                    drawRect(
                        color = if (mod.naniControl || state.tcCurveShotEnabled) purpleAccent else redAccent.copy(alpha = 0.6f),
                        topLeft = Offset(wl, wt),
                        size = Size(wr - wl, wb - wt),
                        style = Stroke(width = 2.2f)
                    )

                    // Trap Markers
                    if (mod.trapMarkers) {
                        val traps = listOf(
                            Offset(size.width * 0.20f, size.height * 0.48f),
                            Offset(size.width * 0.80f, size.height * 0.48f)
                        )
                        for (tr in traps) {
                            drawCircle(AsxarColors.NeonAmber.copy(alpha = 0.14f), 20f, tr)
                            drawCircle(AsxarColors.NeonAmber, 18f, tr, style = Stroke(width = 1.8f))
                            drawCircle(AsxarColors.NeonAmber, 5f, tr)
                        }
                    }

                    // Attack Range Ring
                    val aimR = state.tcAimRadiusPx.toFloat()
                    if (mod.attackRange) {
                        drawCircle(
                            color = purpleAccent.copy(alpha = 0.35f),
                            radius = aimR,
                            center = Offset(playerX, playerY),
                            style = Stroke(width = 1.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f))
                        )
                    }

                    // Kill Aura Ring
                    if (mod.killAura) {
                        drawCircle(
                            color = if (nowMs < killAuraFlashUntilMs) redAccent.copy(alpha = 0.28f) else redAccent.copy(alpha = 0.08f),
                            radius = 78f,
                            center = Offset(playerX, playerY)
                        )
                        drawCircle(redAccent.copy(alpha = 0.5f), 78f, Offset(playerX, playerY), style = Stroke(width = 1.5f))
                    }

                    // FOV Cone
                    val halfFov = Math.toRadians(state.tcAimFovDeg / 2.0).toFloat()
                    drawLine(redAccent.copy(alpha = 0.42f), Offset(playerX, playerY), Offset(playerX + cos(aimAngleRad - halfFov) * aimR, playerY + sin(aimAngleRad - halfFov) * aimR), 1.4f)
                    drawLine(redAccent.copy(alpha = 0.42f), Offset(playerX, playerY), Offset(playerX + cos(aimAngleRad + halfFov) * aimR, playerY + sin(aimAngleRad + halfFov) * aimR), 1.4f)
                    drawLine(skinGlowColor, Offset(playerX, playerY), Offset(playerX + cos(aimAngleRad) * (aimR * 0.72f), playerY + sin(aimAngleRad) * (aimR * 0.72f)), 2.2f)

                    // Tracers to Enemies
                    if (mod.tracers) {
                        for (bot in bots) {
                            if (bot.respawnAtMs == 0L) {
                                drawLine(
                                    color = redAccent.copy(alpha = 0.45f),
                                    start = Offset(playerX, playerY),
                                    end = Offset(bot.x, bot.y),
                                    strokeWidth = 1.4f
                                )
                            }
                        }
                    }

                    // Brawl Ball + Trajectory
                    if (mod.autoGoal || mod.ballTrajectory) {
                        if (mod.ballTrajectory) {
                            drawLine(
                                color = AsxarColors.NeonEmerald.copy(alpha = 0.7f),
                                start = Offset(ballX, ballY),
                                end = Offset(size.width * 0.5f, 12f),
                                strokeWidth = 2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                            )
                        }
                        drawCircle(Color(0xFF38BDF8), 11f, Offset(ballX, ballY))
                        drawCircle(Color.White, 5f, Offset(ballX, ballY))
                    }

                    // AI Teammate + Teammate HP
                    if (mod.teammateHp || mod.followAlly) {
                        if (mod.chams) {
                            drawCircle(AsxarColors.NeonEmerald.copy(alpha = 0.35f), 22f, Offset(allyX, allyY))
                        }
                        drawCircle(AsxarColors.NeonEmerald, 12f, Offset(allyX, allyY))
                        if (mod.teammateHp) {
                            drawRect(Color(0xFF141824), Offset(allyX - 20f, allyY - 24f), Size(40f, 5f))
                            drawRect(AsxarColors.NeonEmerald, Offset(allyX - 20f, allyY - 24f), Size(40f * (allyHp / 100f), 5f))
                        }
                    }

                    // Projectiles
                    for (p in projectiles) {
                        val col = when {
                            p.isSuper -> AsxarColors.NeonAmber
                            p.isPlayer -> skinGlowColor
                            else -> redAccent
                        }
                        drawCircle(col.copy(alpha = 0.32f), if (p.isSuper) 13f else 9f, Offset(p.x, p.y))
                        drawCircle(col, if (p.isSuper) 7f else 5f, Offset(p.x, p.y))
                    }

                    // Player Avatar + Hypercharge Aura + Custom Nickname
                    if (nowMs < hyperActiveUntilMs || mod.chams) {
                        drawCircle(skinGlowColor.copy(alpha = 0.35f), 26f, Offset(playerX, playerY))
                    }
                    drawCircle(skinColor, 14f, Offset(playerX, playerY))
                    drawCircle(Color.White, 5f, Offset(playerX, playerY))
                    drawContext.canvas.nativeCanvas.drawText(mod.customNickname, playerX, playerY - 22f, nickPaint)

                    // Bots + Visual Modules
                    for (bot in bots) {
                        if (bot.respawnAtMs > 0L) {
                            if (mod.respawnTimer) {
                                val rem = ((bot.respawnAtMs - nowMs).coerceAtLeast(0L) / 1000f)
                                drawCircle(AsxarColors.TextMuted.copy(alpha = 0.35f), 16f, Offset(bot.x, bot.y), style = Stroke(2f))
                                drawContext.canvas.nativeCanvas.drawText(
                                    String.format(Locale.US, "%.1fs", rem),
                                    bot.x - 16f,
                                    bot.y + 6f,
                                    labelPaint
                                )
                            }
                            continue
                        }

                        val isLocked = bot.id == lockedTargetId
                        if (mod.chams) {
                            drawCircle(redAccent.copy(alpha = 0.4f), 22f, Offset(bot.x, bot.y))
                        }
                        drawCircle(redAccent, 14f, Offset(bot.x, bot.y))

                        if (mod.playerMarkers) {
                            val dirAng = atan2(bot.y - playerY, bot.x - playerX)
                            val mx = playerX + cos(dirAng) * 34f
                            val my = playerY + sin(dirAng) * 34f
                            drawCircle(if (isLocked) redAccent else AsxarColors.NeonAmber, 3.5f, Offset(mx, my))
                        }

                        if (mod.enemyAmmo) {
                            for (slot in 0 until 3) {
                                val px = bot.x - 14f + slot * 10f
                                val py = bot.y + 20f
                                drawRect(
                                    color = if (slot < bot.ammo) AsxarColors.NeonAmber else Color(0xFF1F2437),
                                    topLeft = Offset(px, py),
                                    size = Size(8f, 4f)
                                )
                            }
                        }

                        if (mod.esp) {
                            val half = 23f
                            val l = bot.x - half
                            val t = bot.y - half
                            val r = bot.x + half
                            val b = bot.y + half
                            val corner = 10f
                            val bc = if (isLocked) redAccent else purpleAccent
                            drawLine(bc, Offset(l, t), Offset(l + corner, t), 2.4f)
                            drawLine(bc, Offset(l, t), Offset(l, t + corner), 2.4f)
                            drawLine(bc, Offset(r, t), Offset(r - corner, t), 2.4f)
                            drawLine(bc, Offset(r, t), Offset(r, t + corner), 2.4f)
                            drawLine(bc, Offset(l, b), Offset(l + corner, b), 2.4f)
                            drawLine(bc, Offset(l, b), Offset(l, b - corner), 2.4f)
                            drawLine(bc, Offset(r, b), Offset(r - corner, b), 2.4f)
                            drawLine(bc, Offset(r, b), Offset(r, b - corner), 2.4f)

                            val hpFrac = (bot.hp / bot.maxHp).coerceIn(0f, 1f)
                            drawRect(Color(0xFF141824), Offset(bot.x - 22f, bot.y - 34f), Size(44f, 5f))
                            drawRect(if (hpFrac > 0.45f) AsxarColors.NeonEmerald else redAccent, Offset(bot.x - 22f, bot.y - 34f), Size(44f * hpFrac, 5f))

                            val distM = hypot(bot.x - playerX, bot.y - playerY) / 22f
                            drawContext.canvas.nativeCanvas.drawText(
                                "B${bot.id} ${String.format(Locale.US, "%.1fm", distM)}",
                                bot.x - 32f,
                                bot.y + 39f,
                                labelPaint
                            )
                        }
                    }
                }
            }

            // In-Arena HUD Readouts (or Hide HUD restore button)
            if (!mod.hideHud) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val topParts = mutableListOf<String>()
                    if (mod.fpsCounter) topParts += "$measuredFps FPS"
                    if (mod.pingDisplay) topParts += "${loopMs}ms"
                    if (mod.dpsCounter) topParts += "DPS:$currentDps"
                    if (mod.autoFarm) topParts += "Coins:$farmCoins"
                    if (mod.autoGoal) topParts += "Goals:$goalsScored"
                    Text(
                        text = topParts.joinToString(" · ").ifEmpty { "ARENA LIVE" },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = purpleAccent
                    )
                    if (mod.coordinates) {
                        Text(
                            text = "XY(${playerX.roundToInt()}, ${playerY.roundToInt()}) · Sup:${superCharge.roundToInt()}% · Hyp:${hyperCharge.roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                            color = AsxarColors.TextSecondary
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallArenaButton(if (simRunning) "Pause" else "Start", redAccent) { simRunning = !simRunning }
                    SmallArenaButton("Reset", purpleAccent) { resetArena() }
                }
            } else {
                SmallArenaButton(
                    label = "Show HUD",
                    accent = purpleAccent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    prefs.updateModMenu { it.copy(hideHud = false) }
                }
            }
        }

        // 5 Category Tabs (Combat, Visuals, Custom, Misc, Aim & Cfg)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ModMenuTab.entries.forEach { tab ->
                val active = selectedTab == tab
                val tabCol = if (tab.ordinal % 2 == 0) redAccent else purpleAccent
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) tabCol.copy(alpha = 0.22f) else AsxarColors.CardSurface)
                        .border(1.dp, if (active) tabCol else AsxarColors.CardBorder, RoundedCornerShape(9.dp))
                        .clickable { selectedTab = tab }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = if (active) tabCol else AsxarColors.TextSecondary
                    )
                }
            }
        }

        when (selectedTab) {
            ModMenuTab.COMBAT -> {
                AsxarToggleRow("AimBot", "Instant target lock inside aim radius (Training)", mod.aimBot, { v -> prefs.updateModMenu { it.copy(aimBot = v) } }, redAccent)
                AsxarToggleRow("Aim Assist", "Smooth magnetic tracking inside FOV", mod.aimAssist, { v -> prefs.updateModMenu { it.copy(aimAssist = v) } }, purpleAccent)
                AsxarToggleRow("Auto Attack", "Continuous fire while enemy in range", mod.autoAttack, { v -> prefs.updateModMenu { it.copy(autoAttack = v) } }, redAccent)
                AsxarToggleRow("Trigger Bot", "Auto fire when crosshair aligns on target", mod.triggerBot, { v -> prefs.updateModMenu { it.copy(triggerBot = v) } }, purpleAccent)
                AsxarToggleRow("Auto Dodge", "Evade incoming enemy projectiles", mod.autoDodge, { v -> prefs.updateModMenu { it.copy(autoDodge = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Kill Aura", "Close-range melee burst ring (78px)", mod.killAura, { v -> prefs.updateModMenu { it.copy(killAura = v) } }, redAccent)
                AsxarToggleRow("Auto Super", "Unleash 3-shot Super wave at 100% charge", mod.autoSuper, { v -> prefs.updateModMenu { it.copy(autoSuper = v) } }, AsxarColors.NeonAmber)
                AsxarToggleRow("Auto Hypercharge", "Boost speed & damage when Hyper ready", mod.autoHypercharge, { v -> prefs.updateModMenu { it.copy(autoHypercharge = v) } }, purpleAccent)
                AsxarToggleRow("Mortis Chain", "Quick dash chain toward low-HP bots", mod.mortisChain, { v -> prefs.updateModMenu { it.copy(mortisChain = v) } }, redAccent)
                AsxarToggleRow("Nani Control", "Steerable shots curving around wall", mod.naniControl, { v -> prefs.updateModMenu { it.copy(naniControl = v) } }, purpleAccent)
                AsxarToggleRow("Auto Goal", "Auto-dribble Brawl Ball into top goal", mod.autoGoal, { v -> prefs.updateModMenu { it.copy(autoGoal = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Auto Farm", "Auto-roam and farm training coins ($farmCoins)", mod.autoFarm, { v -> prefs.updateModMenu { it.copy(autoFarm = v) } }, AsxarColors.NeonAmber)
            }

            ModMenuTab.VISUALS -> {
                AsxarToggleRow("ESP", "Bounding corner frames, HP bars & distance", mod.esp, { v -> prefs.updateModMenu { it.copy(esp = v) } }, redAccent)
                AsxarToggleRow("Chams", "Glowing silhouette aura on characters", mod.chams, { v -> prefs.updateModMenu { it.copy(chams = v) } }, purpleAccent)
                AsxarToggleRow("Enemy Ammo", "3-slot enemy ammo bar indicator", mod.enemyAmmo, { v -> prefs.updateModMenu { it.copy(enemyAmmo = v) } }, AsxarColors.NeonAmber)
                AsxarToggleRow("Player Markers", "Directional threat dots around player", mod.playerMarkers, { v -> prefs.updateModMenu { it.copy(playerMarkers = v) } }, redAccent)
                AsxarToggleRow("Attack Range", "Dashed weapon reach circle", mod.attackRange, { v -> prefs.updateModMenu { it.copy(attackRange = v) } }, purpleAccent)
                AsxarToggleRow("Tracers", "Lines connecting player to enemies", mod.tracers, { v -> prefs.updateModMenu { it.copy(tracers = v) } }, redAccent)
                AsxarToggleRow("Trap Markers", "Highlight training arena hazard traps", mod.trapMarkers, { v -> prefs.updateModMenu { it.copy(trapMarkers = v) } }, AsxarColors.NeonAmber)
                AsxarToggleRow("Teammate HP", "Show AI teammate health bar", mod.teammateHp, { v -> prefs.updateModMenu { it.copy(teammateHp = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Respawn Timer", "Show countdown timer on eliminated bots", mod.respawnTimer, { v -> prefs.updateModMenu { it.copy(respawnTimer = v) } }, purpleAccent)
                AsxarToggleRow("DPS Counter", "Live rolling Damage-Per-Second readout", mod.dpsCounter, { v -> prefs.updateModMenu { it.copy(dpsCounter = v) } }, redAccent)
                AsxarToggleRow("Ball Trajectory", "Predicted Brawl Ball path to goal", mod.ballTrajectory, { v -> prefs.updateModMenu { it.copy(ballTrajectory = v) } }, AsxarColors.NeonEmerald)
            }

            ModMenuTab.CUSTOM -> {
                AsxarCard(borderColor = purpleAccent.copy(alpha = 0.45f)) {
                    Text("Skin Changer", style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PlayerSkinStyle.entries.forEach { sk ->
                            val active = mod.skinStyle == sk
                            SmallArenaButton(sk.label.substringBefore(" "), if (active) Color(sk.primaryHex) else AsxarColors.TextMuted, Modifier.weight(1f)) {
                                prefs.updateModMenu { it.copy(skinStyle = sk) }
                            }
                        }
                    }
                }
                AsxarCard(borderColor = redAccent.copy(alpha = 0.45f)) {
                    Text("World Color", style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ArenaWorldTheme.entries.forEach { wt ->
                            val active = mod.worldTheme == wt
                            SmallArenaButton(wt.label.substringBefore(" "), if (active) Color(wt.gridHex) else AsxarColors.TextMuted, Modifier.weight(1f)) {
                                prefs.updateModMenu { it.copy(worldTheme = wt) }
                            }
                        }
                    }
                }
                AsxarCard(borderColor = purpleAccent.copy(alpha = 0.45f)) {
                    Text("Custom Nickname", style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = mod.customNickname,
                        onValueChange = { nick -> prefs.updateModMenu { it.copy(customNickname = nick.take(16)) } },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = purpleAccent,
                            unfocusedBorderColor = AsxarColors.CardBorder,
                            focusedTextColor = AsxarColors.TextPrimary,
                            unfocusedTextColor = AsxarColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                AsxarToggleRow("Custom HUD", "Styled Red & Purple telemetry HUD", mod.customHud, { v -> prefs.updateModMenu { it.copy(customHud = v) } }, purpleAccent)
                AsxarToggleRow("Hit Sound", "Audio cue on target hit", mod.hitSound, { v -> prefs.updateModMenu { it.copy(hitSound = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Background GIF", "Animated plasma wave backdrop", mod.backgroundGif, { v -> prefs.updateModMenu { it.copy(backgroundGif = v) } }, redAccent)
            }

            ModMenuTab.MISC -> {
                AsxarToggleRow("FPS Counter", "Live Choreographer FPS readout", mod.fpsCounter, { v -> prefs.updateModMenu { it.copy(fpsCounter = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Unlock FPS (120Hz)", "Request max device refresh rate (real Android API)", mod.unlockFps, { v -> prefs.updateModMenu { it.copy(unlockFps = v) } }, redAccent)
                AsxarToggleRow("Disable VSync", "Low-latency UI pacing mode", mod.disableVSync, { v -> prefs.updateModMenu { it.copy(disableVSync = v) } }, purpleAccent)
                AsxarToggleRow("Wider Camera", "Zoom out arena camera to 0.76x", mod.widerCamera, { v -> prefs.updateModMenu { it.copy(widerCamera = v, cameraZoom = if (v) 0.76f else 1.0f) } }, AsxarColors.NeonBlue)
                SliderCard("Camera Settings (Zoom)", "${String.format(Locale.US, "%.2fx", mod.cameraZoom)}", mod.cameraZoom, 0.68f..1.25f, purpleAccent) { z ->
                    prefs.updateModMenu { it.copy(cameraZoom = z, widerCamera = z < 0.9f) }
                }
                AsxarToggleRow("Auto Spin", "Rotate aim direction continuously", mod.autoSpin, { v -> prefs.updateModMenu { it.copy(autoSpin = v) } }, AsxarColors.NeonAmber)
                AsxarToggleRow("Anti AFK", "Keep micro-movement active in arena", mod.antiAfk, { v -> prefs.updateModMenu { it.copy(antiAfk = v) } }, AsxarColors.NeonEmerald)
                AsxarToggleRow("Follow Ally", "Track behind AI teammate bot", mod.followAlly, { v -> prefs.updateModMenu { it.copy(followAlly = v) } }, purpleAccent)
                AsxarToggleRow("Ping Display", "Show live frame loop latency", mod.pingDisplay, { v -> prefs.updateModMenu { it.copy(pingDisplay = v) } }, AsxarColors.NeonBlue)
                AsxarToggleRow("Coordinates", "Show player X/Y coordinates & charges", mod.coordinates, { v -> prefs.updateModMenu { it.copy(coordinates = v) } }, purpleAccent)
                AsxarToggleRow("Hide HUD", "Clean arena view (tap Show HUD to restore)", mod.hideHud, { v -> prefs.updateModMenu { it.copy(hideHud = v) } }, redAccent)
            }

            ModMenuTab.AIM_CFG -> {
                SliderCard("Aim FOV", "${state.tcAimFovDeg}°", state.tcAimFovDeg.toFloat(), 30f..180f, redAccent) { v ->
                    prefs.update { it.copy(tcAimFovDeg = v.roundToInt()) }
                }
                SliderCard("Aim Radius", "${state.tcAimRadiusPx} px", state.tcAimRadiusPx.toFloat(), 80f..340f, purpleAccent) { v ->
                    prefs.update { it.copy(tcAimRadiusPx = v.roundToInt()) }
                }
                SliderCard("Aim Speed", "${(state.tcAimSpeed * 100).roundToInt()}%", state.tcAimSpeed, 0.15f..1.0f, redAccent) { v ->
                    prefs.update { it.copy(tcAimSpeed = v) }
                }
                SliderCard("Aim Smoothness", "${(state.tcAimSmoothness * 100).roundToInt()}%", state.tcAimSmoothness, 0.05f..0.95f, purpleAccent) { v ->
                    prefs.update { it.copy(tcAimSmoothness = v) }
                }
                SliderCard("Trigger Delay", "${state.tcTriggerDelayMs} ms", state.tcTriggerDelayMs.toFloat(), 0f..350f, redAccent) { v ->
                    prefs.update { it.copy(tcTriggerDelayMs = v.roundToInt()) }
                }
                SliderCard("Dodge Reaction", "${state.tcDodgeReactionMs} ms", state.tcDodgeReactionMs.toFloat(), 40f..350f, purpleAccent) { v ->
                    prefs.update { it.copy(tcDodgeReactionMs = v.roundToInt()) }
                }
                AsxarCard(borderColor = purpleAccent.copy(alpha = 0.45f)) {
                    Text("Target Selection", style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TargetSelectionMode.entries.forEach { mode ->
                            val selected = state.tcTargetSelection == mode
                            SmallArenaButton(mode.label, if (selected) redAccent else AsxarColors.TextMuted, Modifier.weight(1f)) {
                                prefs.update { it.copy(tcTargetSelection = mode) }
                            }
                        }
                    }
                }
                @Suppress("UNUSED_VARIABLE")
                val refreshTrigger = presetRefreshKey
                AsxarCard(borderColor = redAccent.copy(alpha = 0.45f)) {
                    Text("Config System · Active: ${state.tcActivePresetName}", style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customPresetName,
                        onValueChange = { customPresetName = it },
                        placeholder = { Text("Preset name", color = AsxarColors.TextMuted, fontSize = 12.sp) },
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
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Slot $slot · $slotTitle", style = MaterialTheme.typography.bodyMedium, color = AsxarColors.TextPrimary, modifier = Modifier.weight(1f))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SmallArenaButton("Save", redAccent) {
                                    prefs.saveTrainingPreset(slot, customPresetName.ifBlank { null })
                                    customPresetName = ""
                                    presetRefreshKey++
                                }
                                SmallArenaButton("Load", purpleAccent) { prefs.loadTrainingPreset(slot) }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    SmallArenaButton("Reset Defaults", AsxarColors.TextSecondary) { prefs.resetTrainingDefaults() }
                }
            }
        }
    }
}

@Composable
private fun SmallArenaButton(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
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
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AsxarColors.TextPrimary)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = AsxarColors.SurfaceDark)
        )
    }
}
