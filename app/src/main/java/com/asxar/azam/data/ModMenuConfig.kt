package com.asxar.azam.data

enum class PlayerSkinStyle(val label: String, val primaryHex: Long, val glowHex: Long) {
    VOID_PURPLE("Void Purple", 0xFFA855F7, 0xFFC084FC),
    CRIMSON_CYBER("Crimson Cyber", 0xFFFF2E4C, 0xFFFB7185),
    GOLD_MECHA("Gold Mecha", 0xFFF59E0B, 0xFFFDE047),
    TOXIC_EMERALD("Toxic Emerald", 0xFF10B981, 0xFF34D399)
}

enum class ArenaWorldTheme(val label: String, val bgHex: Long, val gridHex: Long) {
    OBSIDIAN_RED("Obsidian Red", 0xFF05060C, 0xFFFF2E4C),
    VOID_PURPLE("Void Purple", 0xFF080512, 0xFFA855F7),
    CYBER_SLATE("Cyber Slate", 0xFF060B14, 0xFF38BDF8),
    EMERALD_DARK("Emerald Dark", 0xFF050F0C, 0xFF10B981)
}

data class ModMenuConfig(
    // 1. Combat (Training Mode)
    val aimBot: Boolean = false,
    val aimAssist: Boolean = true,
    val autoAttack: Boolean = false,
    val triggerBot: Boolean = true,
    val autoDodge: Boolean = true,
    val killAura: Boolean = false,
    val autoSuper: Boolean = false,
    val autoHypercharge: Boolean = false,
    val mortisChain: Boolean = false,
    val naniControl: Boolean = false,
    val autoGoal: Boolean = false,
    val autoFarm: Boolean = false,

    // 2. Visuals (Training Mode)
    val esp: Boolean = true,
    val chams: Boolean = false,
    val enemyAmmo: Boolean = true,
    val playerMarkers: Boolean = true,
    val attackRange: Boolean = true,
    val tracers: Boolean = false,
    val trapMarkers: Boolean = true,
    val teammateHp: Boolean = true,
    val respawnTimer: Boolean = true,
    val dpsCounter: Boolean = true,
    val ballTrajectory: Boolean = true,

    // 3. Customization
    val skinStyle: PlayerSkinStyle = PlayerSkinStyle.VOID_PURPLE,
    val worldTheme: ArenaWorldTheme = ArenaWorldTheme.OBSIDIAN_RED,
    val customHud: Boolean = true,
    val hitSound: Boolean = true,
    val customNickname: String = "BRAWLER_PRO",
    val backgroundGif: Boolean = true,

    // 4. Misc
    val fpsCounter: Boolean = true,
    val unlockFps: Boolean = false,
    val disableVSync: Boolean = false,
    val widerCamera: Boolean = false,
    val cameraZoom: Float = 1.0f,
    val autoSpin: Boolean = false,
    val antiAfk: Boolean = false,
    val followAlly: Boolean = false,
    val pingDisplay: Boolean = true,
    val coordinates: Boolean = true,
    val hideHud: Boolean = false
) {
    fun serialize(): String {
        val entries = listOf(
            "aimBot=$aimBot",
            "aimAssist=$aimAssist",
            "autoAttack=$autoAttack",
            "triggerBot=$triggerBot",
            "autoDodge=$autoDodge",
            "killAura=$killAura",
            "autoSuper=$autoSuper",
            "autoHypercharge=$autoHypercharge",
            "mortisChain=$mortisChain",
            "naniControl=$naniControl",
            "autoGoal=$autoGoal",
            "autoFarm=$autoFarm",
            "esp=$esp",
            "chams=$chams",
            "enemyAmmo=$enemyAmmo",
            "playerMarkers=$playerMarkers",
            "attackRange=$attackRange",
            "tracers=$tracers",
            "trapMarkers=$trapMarkers",
            "teammateHp=$teammateHp",
            "respawnTimer=$respawnTimer",
            "dpsCounter=$dpsCounter",
            "ballTrajectory=$ballTrajectory",
            "skinStyle=${skinStyle.name}",
            "worldTheme=${worldTheme.name}",
            "customHud=$customHud",
            "hitSound=$hitSound",
            "customNickname=${customNickname.replace(";", "").replace("=", "").take(18)}",
            "backgroundGif=$backgroundGif",
            "fpsCounter=$fpsCounter",
            "unlockFps=$unlockFps",
            "disableVSync=$disableVSync",
            "widerCamera=$widerCamera",
            "cameraZoom=$cameraZoom",
            "autoSpin=$autoSpin",
            "antiAfk=$antiAfk",
            "followAlly=$followAlly",
            "pingDisplay=$pingDisplay",
            "coordinates=$coordinates",
            "hideHud=$hideHud"
        )
        return entries.joinToString(";")
    }

    companion object {
        fun deserialize(raw: String?): ModMenuConfig {
            if (raw.isNullOrBlank()) return ModMenuConfig()
            val map = HashMap<String, String>()
            for (token in raw.split(";")) {
                val eq = token.indexOf('=')
                if (eq > 0) {
                    map[token.substring(0, eq)] = token.substring(eq + 1)
                }
            }
            fun b(k: String, d: Boolean) = map[k]?.toBooleanStrictOrNull() ?: d
            fun f(k: String, d: Float) = map[k]?.toFloatOrNull() ?: d
            val skin = runCatching {
                PlayerSkinStyle.valueOf(map["skinStyle"] ?: "")
            }.getOrDefault(PlayerSkinStyle.VOID_PURPLE)
            val world = runCatching {
                ArenaWorldTheme.valueOf(map["worldTheme"] ?: "")
            }.getOrDefault(ArenaWorldTheme.OBSIDIAN_RED)
            val nick = map["customNickname"]?.takeIf { it.isNotBlank() } ?: "BRAWLER_PRO"

            return ModMenuConfig(
                aimBot = b("aimBot", false),
                aimAssist = b("aimAssist", true),
                autoAttack = b("autoAttack", false),
                triggerBot = b("triggerBot", true),
                autoDodge = b("autoDodge", true),
                killAura = b("killAura", false),
                autoSuper = b("autoSuper", false),
                autoHypercharge = b("autoHypercharge", false),
                mortisChain = b("mortisChain", false),
                naniControl = b("naniControl", false),
                autoGoal = b("autoGoal", false),
                autoFarm = b("autoFarm", false),
                esp = b("esp", true),
                chams = b("chams", false),
                enemyAmmo = b("enemyAmmo", true),
                playerMarkers = b("playerMarkers", true),
                attackRange = b("attackRange", true),
                tracers = b("tracers", false),
                trapMarkers = b("trapMarkers", true),
                teammateHp = b("teammateHp", true),
                respawnTimer = b("respawnTimer", true),
                dpsCounter = b("dpsCounter", true),
                ballTrajectory = b("ballTrajectory", true),
                skinStyle = skin,
                worldTheme = world,
                customHud = b("customHud", true),
                hitSound = b("hitSound", true),
                customNickname = nick,
                backgroundGif = b("backgroundGif", true),
                fpsCounter = b("fpsCounter", true),
                unlockFps = b("unlockFps", false),
                disableVSync = b("disableVSync", false),
                widerCamera = b("widerCamera", false),
                cameraZoom = f("cameraZoom", 1.0f).coerceIn(0.68f, 1.25f),
                autoSpin = b("autoSpin", false),
                antiAfk = b("antiAfk", false),
                followAlly = b("followAlly", false),
                pingDisplay = b("pingDisplay", true),
                coordinates = b("coordinates", true),
                hideHud = b("hideHud", false)
            )
        }
    }
}
