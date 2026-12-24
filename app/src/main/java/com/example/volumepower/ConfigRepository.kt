package risk.tech.volumebuttons

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import org.json.JSONArray
import org.json.JSONObject

object ActionCatalog {
    val allActions: List<ActionMetadata> = listOf(
        // Navigation & System
        ActionMetadata("none", "No Action", "🚫", "Navigation & System", "Ignore this trigger"),
        ActionMetadata("normal", "Normal Volume", "🔊", "Navigation & System", "Default system volume behavior"),
        ActionMetadata("back", "Back", "⬅️", "Navigation & System", "Press system Back button"),
        ActionMetadata("home", "Home", "🏠", "Navigation & System", "Return to Home screen"),
        ActionMetadata("recents", "Recents", "🗂️", "Navigation & System", "Open Recent Apps overview"),
        ActionMetadata("last_app", "Switch to Last App", "🔄", "Navigation & System", "Instantly flip back to previous app"),
        ActionMetadata("split_screen", "Toggle Split Screen", "🪟", "Navigation & System", "Enter or exit split-screen mode"),
        ActionMetadata("lock", "Lock Screen", "🔒", "Navigation & System", "Lock device immediately"),
        ActionMetadata("screenshot", "Take Screenshot", "📸", "Navigation & System", "Capture current screen"),
        ActionMetadata("power", "Power Menu", "⏻", "Navigation & System", "Open Android power dialog"),
        ActionMetadata("voice_command", "Voice Assistant", "🎙️", "Navigation & System", "Trigger voice assistant"),
        ActionMetadata("web_search", "Web Search", "🔍", "Navigation & System", "Launch quick web search"),

        // Quick Toggles & Display
        ActionMetadata("flashlight", "Toggle Flashlight", "🔦", "Quick Toggles", "Turn rear torch on or off"),
        ActionMetadata("torch_dim", "Flashlight Low (30%)", "🕯️", "Quick Toggles", "Dim torch (Android 13+ supported devices)"),
        ActionMetadata("torch_bright", "Flashlight Max (100%)", "☀️", "Quick Toggles", "Full-power torch (Android 13+)"),
        ActionMetadata("dnd", "Toggle Do Not Disturb", "🌙", "Quick Toggles", "Switch DND priority mode"),
        ActionMetadata("ringer_cycle", "Cycle Ringer (Ring/Vibrate/Silent)", "🔔", "Quick Toggles", "Rotate between Ring, Vibrate, and Silent"),
        ActionMetadata("wifi", "Toggle Wi-Fi", "📶", "Quick Toggles", "Toggle Wi-Fi or open Internet Panel"),
        ActionMetadata("bluetooth", "Toggle Bluetooth", "🦷", "Quick Toggles", "Toggle Bluetooth or open BT settings"),
        ActionMetadata("auto_rotate", "Toggle Auto Rotate", "🔃", "Quick Toggles", "Lock/unlock screen rotation"),
        ActionMetadata("auto_brightness", "Toggle Auto Brightness", "🌗", "Quick Toggles", "Switch adaptive vs manual brightness"),
        ActionMetadata("brightness_plus", "Increase Brightness (+)", "🔆", "Quick Toggles", "Raise screen brightness"),
        ActionMetadata("brightness_minus", "Decrease Brightness (-)", "🔅", "Quick Toggles", "Lower screen brightness"),
        ActionMetadata("brightness_0", "Brightness Min (0%)", "🌑", "Quick Toggles", "Set minimum brightness"),
        ActionMetadata("brightness_50", "Brightness Mid (50%)", "🌓", "Quick Toggles", "Set medium brightness"),
        ActionMetadata("brightness_100", "Brightness Max (100%)", "🌕", "Quick Toggles", "Set maximum brightness"),
        ActionMetadata("notifications", "Notification Shade", "⬇️", "Quick Toggles", "Expand notification panel"),
        ActionMetadata("quick_settings", "Quick Settings Panel", "⚙️", "Quick Toggles", "Expand quick settings tiles"),

        // Media & Gestures
        ActionMetadata("media_play_pause", "Play / Pause Media", "⏯️", "Media & Gestures", "Toggle active media playback"),
        ActionMetadata("media_next", "Next Track", "⏭️", "Media & Gestures", "Skip to next song or video"),
        ActionMetadata("media_previous", "Previous Track", "⏮️", "Media & Gestures", "Go to previous track"),
        ActionMetadata("media_mute", "Mute / Unmute Media", "🔇", "Media & Gestures", "Toggle media audio mute"),
        ActionMetadata("volume_control", "Open Volume Panel", "🎚️", "Media & Gestures", "Show Android volume sliders"),
        ActionMetadata("volume_up", "Media Volume Up", "🔼", "Media & Gestures", "Raise media volume one step"),
        ActionMetadata("volume_down", "Media Volume Down", "🔽", "Media & Gestures", "Lower media volume one step"),
        ActionMetadata("doomscroll_up", "Doomscroll Up (Next Post)", "⬆️", "Media & Gestures", "Automated swipe up gesture"),
        ActionMetadata("doomscroll_down", "Doomscroll Down (Prev Post)", "⬇️", "Media & Gestures", "Automated swipe down gesture"),

        // Apps & Automation
        ActionMetadata("switch_profile", "Cycle Active Profile", "🧩", "Apps & Automation", "Switch to your next button profile"),
        ActionMetadata("pause_app_10s", "Pause Mapper (10s)", "⏸️", "Apps & Automation", "Temporarily restore normal volume for 10s"),
        ActionMetadata("pause_app_60s", "Pause Mapper (60s)", "⏳", "Apps & Automation", "Temporarily restore normal volume for 1 min"),
        ActionMetadata("close_all_apps", "Clear Recent Apps", "🧹", "Apps & Automation", "Open Recents and tap Clear All"),
        ActionMetadata("launch_this_app", "Open Volume Buttons Mapper", "🎛️", "Apps & Automation", "Launch this app dashboard"),
        ActionMetadata("camera", "Open Camera", "📷", "Apps & Automation", "Launch default camera"),
        ActionMetadata("dialer", "Open Phone Dialer", "📞", "Apps & Automation", "Launch phone dialer"),
        ActionMetadata("browser", "Open Web Browser", "🌐", "Apps & Automation", "Launch web browser"),
        ActionMetadata("settings", "Open System Settings", "🛠️", "Apps & Automation", "Launch Android Settings")
    )

    private val byId = allActions.associateBy { it.id }

    fun find(id: String): ActionMetadata? = byId[id]

    fun formatActionLabel(context: Context, actionId: String, macros: List<MacroAction> = emptyList()): String {
        if (actionId.startsWith("app:")) {
            val pkg = actionId.substring(4)
            return try {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(pkg, 0)
                "📱 Launch ${pm.getApplicationLabel(appInfo)}"
            } catch (e: Exception) {
                "📱 Launch Custom App ($pkg)"
            }
        }
        if (actionId.startsWith("macro:")) {
            val macroId = actionId.substring(6)
            val macro = macros.firstOrNull { it.id == macroId }
            return "⚡ Macro: ${macro?.name ?: "Deleted Macro"}"
        }
        if (actionId.startsWith("url:")) {
            return "🔗 Open URL: ${actionId.substring(4)}"
        }
        val meta = byId[actionId]
        return if (meta != null) "${meta.emoji} ${meta.title}" else "🔊 Normal Volume"
    }
}

object ConfigRepository {
    const val KEY_PROFILES_JSON = "mapper_profiles_json"
    const val KEY_MACROS_JSON = "mapper_macros_json"
    const val KEY_EXCLUDED_PKGS = "mapper_excluded_packages"
    const val KEY_ACTIVE_PROFILE = "mapper_active_profile_id"

    fun loadConfig(context: Context): MapperConfig {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        return loadConfig(prefs)
    }

    fun loadConfig(prefs: SharedPreferences): MapperConfig {
        val globalBindings = mutableMapOf<String, String>()
        for (trigger in TriggerKey.entries) {
            globalBindings[trigger.prefKey] = prefs.getString(trigger.prefKey, trigger.defaultAction) ?: trigger.defaultAction
        }

        val profiles = parseProfiles(prefs.getString(KEY_PROFILES_JSON, null))
        val macros = parseMacros(prefs.getString(KEY_MACROS_JSON, null))
        val excluded = prefs.getStringSet(KEY_EXCLUDED_PKGS, emptySet())?.toSet() ?: emptySet()

        return MapperConfig(
            masterToggle = prefs.getBoolean("master_toggle", false),
            bypassVolumeDialog = prefs.getBoolean("bypass_volume_dialog", false),
            bypassInCall = prefs.getBoolean("bypass_in_call", true),
            bypassCamera = prefs.getBoolean("bypass_camera", true),
            bypassAlarm = prefs.getBoolean("bypass_alarm", true),
            pocketDetection = prefs.getBoolean("pocket_detection", true),
            mediaConditionalEnabled = prefs.getBoolean("media_conditional_enable", false),
            upDoubleEnable = prefs.getBoolean("up_double_enable", false),
            upTripleEnable = prefs.getBoolean("up_triple_enable", false),
            upOffDoubleEnable = prefs.getBoolean("up_off_double_enable", false),
            downDoubleEnable = prefs.getBoolean("down_double_enable", false),
            downTripleEnable = prefs.getBoolean("down_triple_enable", false),
            downOffDoubleEnable = prefs.getBoolean("down_off_double_enable", false),
            comboEnable = prefs.getBoolean("combo_enable", false),
            longPressMs = prefs.getInt("timing_long_press_ms", 500).toLong().coerceIn(200L, 1200L),
            multiTapWindowMs = prefs.getInt("timing_double_tap_ms", 300).toLong().coerceIn(150L, 600L),
            vibrateEnable = prefs.getBoolean("vibrate_enable", false),
            vibrateIntensity = prefs.getInt("vibrate_intensity", 50),
            torchStrengthPercent = prefs.getInt("torch_strength_percent", 100).coerceIn(10, 100),
            torchAutoOffMinutes = prefs.getInt("torch_auto_off_min", 0).coerceIn(0, 30),
            doomscrollDurationMs = prefs.getInt("doomscroll_duration_ms", 250).toLong().coerceIn(100L, 600L),
            doomscrollDistancePercent = prefs.getInt("doomscroll_distance_pct", 60).coerceIn(30, 85),
            activeProfileId = prefs.getString(KEY_ACTIVE_PROFILE, MapperConfig.DEFAULT_PROFILE_ID) ?: MapperConfig.DEFAULT_PROFILE_ID,
            globalBindings = globalBindings,
            excludedPackages = excluded,
            profiles = profiles,
            macros = macros
        )
    }

    /**
     * Resolves which profile applies for the current foreground app, and returns
     * (resolvedProfileName, resolvedActionId).
     */
    fun resolveAction(
        config: MapperConfig,
        trigger: TriggerKey,
        foregroundPackage: String,
        isMediaPlaying: Boolean
    ): Pair<String, String> {
        // 1. Auto-activated per-app profile takes top priority
        val appProfile = if (foregroundPackage.isNotEmpty()) {
            config.profiles.firstOrNull { it.targetPackages.contains(foregroundPackage) }
        } else null

        if (appProfile != null) {
            val bound = appProfile.bindings[trigger.prefKey]
            if (!bound.isNullOrEmpty()) {
                return appProfile.name to bound
            }
        }

        // 2. Conditional Media Mode: when music/media is actively playing, long press skips tracks
        if (config.mediaConditionalEnabled && isMediaPlaying) {
            if (trigger == TriggerKey.UP_LONG || trigger == TriggerKey.UP_OFF_LONG) {
                return "Media Active" to "media_next"
            }
            if (trigger == TriggerKey.DOWN_LONG || trigger == TriggerKey.DOWN_OFF_LONG) {
                return "Media Active" to "media_previous"
            }
        }

        // 3. Active manual profile (if not Default)
        if (config.activeProfileId != MapperConfig.DEFAULT_PROFILE_ID) {
            val activeProfile = config.profiles.firstOrNull { it.id == config.activeProfileId }
            if (activeProfile != null) {
                val bound = activeProfile.bindings[trigger.prefKey]
                if (!bound.isNullOrEmpty()) {
                    return activeProfile.name to bound
                }
            }
        }

        // 4. Default global binding
        val action = config.globalBindings[trigger.prefKey] ?: trigger.defaultAction
        return "Default" to action
    }

    fun saveProfiles(context: Context, profiles: List<ButtonProfile>) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString(KEY_PROFILES_JSON, serializeProfiles(profiles)).apply()
    }

    fun saveMacros(context: Context, macros: List<MacroAction>) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString(KEY_MACROS_JSON, serializeMacros(macros)).apply()
    }

    fun saveExcludedPackages(context: Context, packages: Set<String>) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putStringSet(KEY_EXCLUDED_PKGS, packages).apply()
    }

    fun setActiveProfileId(context: Context, profileId: String) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString(KEY_ACTIVE_PROFILE, profileId).apply()
    }

    fun getBuiltInStarterProfiles(): List<ButtonProfile> = listOf(
        ButtonProfile(
            id = "preset_doomscroll",
            name = "Doomscroll & Reading",
            emoji = "📜",
            bindings = mapOf(
                TriggerKey.UP_SINGLE.prefKey to "doomscroll_down",
                TriggerKey.DOWN_SINGLE.prefKey to "doomscroll_up",
                TriggerKey.UP_LONG.prefKey to "volume_up",
                TriggerKey.DOWN_LONG.prefKey to "volume_down"
            )
        ),
        ButtonProfile(
            id = "preset_driving",
            name = "Driving & Media",
            emoji = "🚗",
            bindings = mapOf(
                TriggerKey.UP_SINGLE.prefKey to "normal",
                TriggerKey.DOWN_SINGLE.prefKey to "normal",
                TriggerKey.UP_LONG.prefKey to "media_next",
                TriggerKey.DOWN_LONG.prefKey to "media_previous",
                TriggerKey.COMBO_BOTH_PRESS.prefKey to "media_play_pause"
            )
        ),
        ButtonProfile(
            id = "preset_work",
            name = "Work & Focus",
            emoji = "💼",
            bindings = mapOf(
                TriggerKey.UP_LONG.prefKey to "dnd",
                TriggerKey.DOWN_LONG.prefKey to "ringer_cycle",
                TriggerKey.COMBO_BOTH_PRESS.prefKey to "screenshot"
            )
        )
    )

    fun serializeProfiles(profiles: List<ButtonProfile>): String {
        val arr = JSONArray()
        for (p in profiles) {
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("name", p.name)
            obj.put("emoji", p.emoji)
            val bObj = JSONObject()
            p.bindings.forEach { (k, v) -> bObj.put(k, v) }
            obj.put("bindings", bObj)
            val pkgArr = JSONArray()
            p.targetPackages.forEach { pkgArr.put(it) }
            obj.put("targetPackages", pkgArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun parseProfiles(json: String?): List<ButtonProfile> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<ButtonProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val bObj = obj.optJSONObject("bindings")
                val bindings = mutableMapOf<String, String>()
                if (bObj != null) {
                    val keys = bObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        bindings[k] = bObj.optString(k, "none")
                    }
                }
                val pkgArr = obj.optJSONArray("targetPackages")
                val pkgs = mutableSetOf<String>()
                if (pkgArr != null) {
                    for (j in 0 until pkgArr.length()) {
                        pkgs.add(pkgArr.getString(j))
                    }
                }
                list.add(
                    ButtonProfile(
                        id = obj.getString("id"),
                        name = obj.getString("name"),
                        emoji = obj.optString("emoji", "🎛️"),
                        bindings = bindings,
                        targetPackages = pkgs
                    )
                )
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun serializeMacros(macros: List<MacroAction>): String {
        val arr = JSONArray()
        for (m in macros) {
            val obj = JSONObject()
            obj.put("id", m.id)
            obj.put("name", m.name)
            val stepsArr = JSONArray()
            for (s in m.steps) {
                val sObj = JSONObject()
                sObj.put("actionId", s.actionId)
                sObj.put("delayMs", s.delayMs)
                stepsArr.put(sObj)
            }
            obj.put("steps", stepsArr)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun parseMacros(json: String?): List<MacroAction> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(json)
            val list = mutableListOf<MacroAction>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val stepsArr = obj.optJSONArray("steps") ?: JSONArray()
                val steps = mutableListOf<MacroStep>()
                for (j in 0 until stepsArr.length()) {
                    val sObj = stepsArr.getJSONObject(j)
                    steps.add(MacroStep(sObj.getString("actionId"), sObj.optLong("delayMs", 0L)))
                }
                list.add(MacroAction(obj.getString("id"), obj.getString("name"), steps))
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun exportBackupJson(context: Context): String {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val root = JSONObject()
        root.put("schemaVersion", 2)
        root.put("exportedAt", System.currentTimeMillis())

        val settingsObj = JSONObject()
        for ((key, value) in prefs.all) {
            when (value) {
                is Boolean -> settingsObj.put(key, value)
                is Int -> settingsObj.put(key, value)
                is Long -> settingsObj.put(key, value)
                is Float -> settingsObj.put(key, value.toDouble())
                is String -> settingsObj.put(key, value)
                is Set<*> -> {
                    val arr = JSONArray()
                    value.forEach { if (it is String) arr.put(it) }
                    settingsObj.put(key, arr)
                }
            }
        }
        root.put("preferences", settingsObj)
        return root.toString(2)
    }

    fun importBackupJson(context: Context, jsonText: String): Boolean {
        return try {
            val root = JSONObject(jsonText)
            val prefsObj = root.getJSONObject("preferences")
            val editor = PreferenceManager.getDefaultSharedPreferences(context).edit()
            val keys = prefsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = prefsObj.get(k)
                when (v) {
                    is Boolean -> editor.putBoolean(k, v)
                    is Int -> editor.putInt(k, v)
                    is Long -> editor.putInt(k, v.toInt())
                    is Double -> editor.putFloat(k, v.toFloat())
                    is String -> editor.putString(k, v)
                    is JSONArray -> {
                        val set = mutableSetOf<String>()
                        for (i in 0 until v.length()) {
                            set.add(v.getString(i))
                        }
                        editor.putStringSet(k, set)
                    }
                }
            }
            editor.apply()
            true
        } catch (e: Exception) {
            false
        }
    }
}
