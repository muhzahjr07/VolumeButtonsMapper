package risk.tech.volumebuttons

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager

class VolumePowerAccessibilityService : AccessibilityService(),
    SharedPreferences.OnSharedPreferenceChangeListener,
    SensorEventListener {

    private val handler = Handler(Looper.getMainLooper())
    private val scheduledRunnables = mutableMapOf<String, Runnable>()

    @Volatile
    private var config: MapperConfig = MapperConfig()

    private var currentForegroundPackage: String = ""
    private var isFlashlightOn = false
    private var rearFlashCameraId: String? = null
    private var cameraManager: CameraManager? = null
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (rearFlashCameraId == null || cameraId == rearFlashCameraId) {
                isFlashlightOn = enabled
            }
        }
    }
    private val torchAutoOffRunnable = Runnable {
        if (isFlashlightOn) {
            setTorch(false)
        }
    }

    private var sensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    @Volatile
    private var isProximityNear: Boolean = false
    private var proximityRegistered: Boolean = false

    private var mediaSession: MediaSession? = null
    private var isVolumePanelVisible = false
    private var isWaitingToClickClearAll = false
    private var isTemporarilyPaused = false
    private var screenStateReceiver: BroadcastReceiver? = null

    private val resetVolumePanelRunnable = Runnable {
        isVolumePanelVisible = false
        syncMediaSession()
    }

    private val resumeFromPauseRunnable = Runnable {
        isTemporarilyPaused = false
        handler.post {
            Toast.makeText(this, "Volume Buttons Mapper resumed", Toast.LENGTH_SHORT).show()
        }
    }

    private val gestureEngine = GestureDetectorEngine(
        scheduler = object : GestureDetectorEngine.TimerScheduler {
            override fun postDelayed(tag: String, delayMs: Long, action: () -> Unit) {
                cancel(tag)
                val r = Runnable {
                    scheduledRunnables.remove(tag)
                    action()
                }
                scheduledRunnables[tag] = r
                handler.postDelayed(r, delayMs)
            }

            override fun cancel(tag: String) {
                scheduledRunnables.remove(tag)?.let { handler.removeCallbacks(it) }
            }
        },
        onTrigger = { trigger, keyCode ->
            handleResolvedTrigger(trigger, keyCode)
        },
        onVolumeRepeatStep = { keyCode ->
            adjustDefaultVolume(keyCode)
        }
    )

    companion object {
        private val CAMERA_KEYWORDS = listOf("camera", "cam", "opencamera", "gcam", "snap")
        private val ALARM_KEYWORDS = listOf("deskclock", "clock", "alarm", "timely")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
        config = ConfigRepository.loadConfig(prefs)

        try {
            cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            rearFlashCameraId = findFlashCameraId(cameraManager!!)
            cameraManager?.registerTorchCallback(torchCallback, handler)
        } catch (_: Exception) {}

        try {
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            proximitySensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        } catch (_: Exception) {}

        mediaSession = MediaSession(this, "VolumePowerSession").apply {
            setPlaybackState(
                PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1.0f)
                    .build()
            )
            setPlaybackToRemote(object : android.media.VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                override fun onAdjustVolume(direction: Int) {}
            })
        }

        syncMediaSession()

        screenStateReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                syncMediaSession()
                updateProximityListening()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenStateReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        updateProximityListening()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (sharedPreferences != null) {
            config = ConfigRepository.loadConfig(sharedPreferences)
            updateProximityListening()
            VolumeMapperTileService.requestTileUpdate(this)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        gestureEngine.reset()
        handler.removeCallbacksAndMessages(null)
        try {
            PreferenceManager.getDefaultSharedPreferences(this)
                .unregisterOnSharedPreferenceChangeListener(this)
        } catch (_: Exception) {}
        try { cameraManager?.unregisterTorchCallback(torchCallback) } catch (_: Exception) {}
        unregisterProximity()
        screenStateReceiver?.let {
            try { unregisterReceiver(it) } catch (_: Exception) {}
        }
        mediaSession?.isActive = false
        mediaSession?.release()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_PROXIMITY) {
            val maxRange = proximitySensor?.maximumRange ?: 5f
            val threshold = minOf(maxRange, 3f)
            isProximityNear = event.values.firstOrNull()?.let { it < threshold } ?: false
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun updateProximityListening() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val needSensor = config.masterToggle && config.pocketDetection && !pm.isInteractive && proximitySensor != null
        if (needSensor && !proximityRegistered) {
            try {
                sensorManager?.registerListener(this, proximitySensor, SensorManager.SENSOR_DELAY_NORMAL)
                proximityRegistered = true
            } catch (_: Exception) {}
        } else if (!needSensor && proximityRegistered) {
            unregisterProximity()
            isProximityNear = false
        }
    }

    private fun unregisterProximity() {
        if (proximityRegistered) {
            try { sensorManager?.unregisterListener(this) } catch (_: Exception) {}
            proximityRegistered = false
        }
    }

    private fun findFlashCameraId(cm: CameraManager): String? {
        var fallbackId: String? = null
        return try {
            for (id in cm.cameraIdList) {
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    return id
                }
                if (fallbackId == null) fallbackId = id
            }
            fallbackId ?: cm.cameraIdList.firstOrNull()
        } catch (_: Exception) {
            null
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        if (isWaitingToClickClearAll) {
            attemptClickClearAll()
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: ""
            val cls = event.className?.toString() ?: ""

            if (pkg == "com.android.systemui" &&
                (cls.contains("Volume", ignoreCase = true) || cls.contains("Slider", ignoreCase = true))
            ) {
                isVolumePanelVisible = true
                handler.removeCallbacks(resetVolumePanelRunnable)
                handler.postDelayed(resetVolumePanelRunnable, 4000)
                return
            }

            if (pkg.isNotEmpty() && pkg != "com.android.systemui" && !pkg.contains("inputmethod")) {
                currentForegroundPackage = pkg
            }
        }
    }

    override fun onInterrupt() {}

    private fun syncMediaSession() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            mediaSession?.isActive = !pm.isInteractive && config.masterToggle
        } catch (_: Exception) {}
    }

    private fun checkBypassReason(isScreenOn: Boolean): String? {
        if (!config.masterToggle) return "Master toggle off"
        if (isTemporarilyPaused) return "Temporarily paused"

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (config.bypassInCall) {
            val mode = audioManager.mode
            if (mode == AudioManager.MODE_IN_CALL ||
                mode == AudioManager.MODE_IN_COMMUNICATION ||
                mode == AudioManager.MODE_RINGTONE
            ) {
                return "Active Phone Call"
            }
        }

        if (!isScreenOn && config.pocketDetection && isProximityNear) {
            return "Pocket Detected"
        }

        if (isScreenOn) {
            if (config.bypassVolumeDialog && isVolumePanelVisible) {
                mediaSession?.isActive = false
                handler.removeCallbacks(resetVolumePanelRunnable)
                handler.postDelayed(resetVolumePanelRunnable, 4000)
                return "Volume Panel Open"
            }

            val pkgLower = currentForegroundPackage.lowercase()
            if (pkgLower.isNotEmpty()) {
                if (config.excludedPackages.contains(currentForegroundPackage)) {
                    return "Excluded App ($currentForegroundPackage)"
                }
                if (config.bypassCamera && CAMERA_KEYWORDS.any { pkgLower.contains(it) }) {
                    return "Camera Active"
                }
                if (config.bypassAlarm && ALARM_KEYWORDS.any { pkgLower.contains(it) }) {
                    return "Alarm / Clock Active"
                }
            }
        }
        return null
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.onKeyEvent(event)
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val isScreenOn = pm.isInteractive

        val bypassReason = checkBypassReason(isScreenOn)
        if (bypassReason != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val keyName = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) "Vol Up" else "Vol Down"
                KeyTestEventBus.emit(
                    KeyTestEvent(
                        triggerLabel = "$keyName (Bypassed)",
                        actionLabel = "Normal System Volume",
                        profileName = "Bypass",
                        bypassedReason = bypassReason
                    )
                )
            }
            return super.onKeyEvent(event)
        }

        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val isMediaPlaying = audioManager.isMusicActive

        val upSingle = ConfigRepository.resolveAction(config, TriggerKey.UP_SINGLE, currentForegroundPackage, isMediaPlaying).second
        val upLong = ConfigRepository.resolveAction(config, TriggerKey.UP_LONG, currentForegroundPackage, isMediaPlaying).second
        val downSingle = ConfigRepository.resolveAction(config, TriggerKey.DOWN_SINGLE, currentForegroundPackage, isMediaPlaying).second
        val downLong = ConfigRepository.resolveAction(config, TriggerKey.DOWN_LONG, currentForegroundPackage, isMediaPlaying).second

        val policy = GestureDetectorEngine.KeyPolicy(
            longPressMs = config.longPressMs,
            multiTapWindowMs = config.multiTapWindowMs,
            comboEnabled = config.comboEnable,
            upDoubleEnabled = config.upDoubleEnable,
            upTripleEnabled = config.upTripleEnable,
            upOffDoubleEnabled = config.upOffDoubleEnable,
            upLongIsRepeatNormal = (upSingle == "normal" && (upLong == "normal" || upLong == "none")),
            downDoubleEnabled = config.downDoubleEnable,
            downTripleEnabled = config.downTripleEnable,
            downOffDoubleEnabled = config.downOffDoubleEnable,
            downLongIsRepeatNormal = (downSingle == "normal" && (downLong == "normal" || downLong == "none"))
        )

        return when (event.action) {
            KeyEvent.ACTION_DOWN -> gestureEngine.onKeyDown(keyCode, event.repeatCount, isScreenOn, policy)
            KeyEvent.ACTION_UP -> gestureEngine.onKeyUp(keyCode, isScreenOn, policy)
            else -> super.onKeyEvent(event)
        }
    }

    private fun handleResolvedTrigger(trigger: TriggerKey, keyCode: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val isMediaPlaying = audioManager.isMusicActive
        val (profileName, actionId) = ConfigRepository.resolveAction(
            config = config,
            trigger = trigger,
            foregroundPackage = currentForegroundPackage,
            isMediaPlaying = isMediaPlaying
        )

        KeyTestEventBus.emit(
            KeyTestEvent(
                triggerLabel = trigger.label,
                actionLabel = ActionCatalog.formatActionLabel(this, actionId, config.macros),
                profileName = profileName
            )
        )

        performAction(actionId, keyCode)
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        try {
            if (!config.vibrateEnable) return
            val intensity = config.vibrateIntensity
            val amplitude = ((intensity * 255) / 100).coerceIn(1, 255)
            val duration = intensity.toLong().coerceAtLeast(10L)

            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            }
        } catch (_: Exception) {}
    }

    private fun adjustDefaultVolume(keyCode: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager.adjustSuggestedStreamVolume(direction, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
    }

    private fun performAction(action: String, keyCode: Int, isMacroStep: Boolean = false) {
        if (!isMacroStep && action != "none" && action != "normal") {
            vibrate()
        }

        if (action.startsWith("macro:")) {
            val macroId = action.substring(6)
            val macro = config.macros.firstOrNull { it.id == macroId }
            if (macro != null && macro.steps.isNotEmpty()) {
                executeMacro(macro, keyCode)
            } else {
                handler.post { Toast.makeText(this, "Macro not found", Toast.LENGTH_SHORT).show() }
            }
            return
        }

        if (action.startsWith("app:")) {
            val pkg = action.substring(4)
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                launchApp(intent)
            } else {
                handler.post { Toast.makeText(this, "App not installed", Toast.LENGTH_SHORT).show() }
            }
            return
        }

        if (action.startsWith("url:")) {
            val rawUrl = action.substring(4).trim()
            val normalized = if (rawUrl.contains("://")) rawUrl else "https://$rawUrl"
            launchApp(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
            return
        }

        when (action) {
            "none" -> return
            "normal" -> adjustDefaultVolume(keyCode)
            "lock" -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            "power" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "last_app" -> {
                performGlobalAction(GLOBAL_ACTION_RECENTS)
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_RECENTS) }, 180L)
            }
            "split_screen" -> performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            "screenshot" -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "voice_command" -> launchApp(Intent(Intent.ACTION_VOICE_COMMAND))
            "web_search" -> launchApp(Intent(Intent.ACTION_WEB_SEARCH))

            "wifi" -> toggleWifi()
            "bluetooth" -> toggleBluetooth()
            "dnd" -> toggleDnd()
            "ringer_cycle" -> cycleRingerMode()
            "flashlight" -> toggleFlashlight(config.torchStrengthPercent)
            "torch_dim" -> toggleFlashlight(30)
            "torch_bright" -> toggleFlashlight(100)

            "auto_rotate" -> checkWriteSettingsAndRun {
                val current = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
                Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (current == 1) 0 else 1)
            }
            "auto_brightness" -> checkWriteSettingsAndRun {
                val current = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                val nextMode = if (current == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                } else {
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                }
                Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, nextMode)
            }
            "brightness_plus" -> adjustBrightness(+25)
            "brightness_minus" -> adjustBrightness(-25)
            "brightness_0" -> setBrightness(1)
            "brightness_50" -> setBrightness(128)
            "brightness_100" -> setBrightness(255)

            "volume_control" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI)
            }
            "volume_up" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            "volume_down" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
            "media_mute" -> {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
            }
            "media_next" -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            "media_previous" -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "media_play_pause" -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "doomscroll_up" -> performDoomscroll(isUp = true)
            "doomscroll_down" -> performDoomscroll(isUp = false)

            "switch_profile" -> cycleManualProfile()
            "launch_this_app" -> {
                val intent = Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                launchApp(intent)
            }
            "pause_app_10s" -> pauseTemporarily(10)
            "pause_app_60s" -> pauseTemporarily(60)
            "close_all_apps" -> {
                isWaitingToClickClearAll = true
                handler.post { Toast.makeText(this, "Clearing recent apps...", Toast.LENGTH_SHORT).show() }
                performGlobalAction(GLOBAL_ACTION_RECENTS)
                handler.postDelayed({ attemptClickClearAll() }, 500)
                handler.postDelayed({
                    attemptClickClearAll()
                    isWaitingToClickClearAll = false
                }, 1000)
            }

            "camera" -> launchApp(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            "dialer" -> launchApp(Intent(Intent.ACTION_DIAL))
            "browser" -> launchApp(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
            "settings" -> launchApp(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun executeMacro(macro: MacroAction, keyCode: Int) {
        var cumulativeDelay = 0L
        for (step in macro.steps) {
            cumulativeDelay += step.delayMs.coerceAtLeast(0L)
            if (step.actionId.startsWith("macro:")) continue // prevent recursion
            val stepAction = step.actionId
            if (cumulativeDelay == 0L) {
                performAction(stepAction, keyCode, isMacroStep = true)
            } else {
                handler.postDelayed({
                    performAction(stepAction, keyCode, isMacroStep = true)
                }, cumulativeDelay)
            }
        }
    }

    private fun cycleManualProfile() {
        val manualProfiles = listOf(ButtonProfile(MapperConfig.DEFAULT_PROFILE_ID, "Default", "🎛️")) +
            config.profiles.filter { it.targetPackages.isEmpty() }
        if (manualProfiles.size <= 1) {
            handler.post { Toast.makeText(this, "Add profiles in Profiles & Rules to cycle", Toast.LENGTH_SHORT).show() }
            return
        }
        val currentIdx = manualProfiles.indexOfFirst { it.id == config.activeProfileId }.coerceAtLeast(0)
        val next = manualProfiles[(currentIdx + 1) % manualProfiles.size]
        ConfigRepository.setActiveProfileId(this, next.id)
        handler.post { Toast.makeText(this, "Profile: ${next.emoji} ${next.name}", Toast.LENGTH_SHORT).show() }
    }

    private fun pauseTemporarily(seconds: Int) {
        isTemporarilyPaused = true
        handler.removeCallbacks(resumeFromPauseRunnable)
        handler.post { Toast.makeText(this, "Volume Buttons Mapper paused for ${seconds}s", Toast.LENGTH_SHORT).show() }
        handler.postDelayed(resumeFromPauseRunnable, seconds * 1000L)
    }

    private fun adjustBrightness(delta: Int) = checkWriteSettingsAndRun {
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        val current = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val next = (current + delta).coerceIn(1, 255)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
    }

    private fun setBrightness(value: Int) = checkWriteSettingsAndRun {
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, value.coerceIn(1, 255))
    }

    private fun toggleWifi() {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
                @Suppress("DEPRECATION")
                wifiManager.isWifiEnabled = !wifiManager.isWifiEnabled
            } else {
                val intent = Intent(Settings.Panel.ACTION_WIFI).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                startActivity(intent)
            }
        } catch (_: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    startActivity(Intent(Settings.Panel.ACTION_WIFI).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                } catch (_: Exception) {}
            }
        }
    }

    private fun toggleBluetooth() {
        try {
            val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
            val bluetoothAdapter = bluetoothManager.adapter ?: return
            val wasEnabled = bluetoothAdapter.isEnabled
            @Suppress("DEPRECATION")
            if (wasEnabled) bluetoothAdapter.disable() else bluetoothAdapter.enable()
            handler.postDelayed({
                try {
                    if (bluetoothAdapter.isEnabled == wasEnabled) {
                        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        startActivity(intent)
                        handler.post { Toast.makeText(this, "Direct Bluetooth toggle restricted by Android.", Toast.LENGTH_SHORT).show() }
                    }
                } catch (_: Exception) {}
            }, 300)
        } catch (_: Exception) {
            handler.post { Toast.makeText(this, "Please grant Bluetooth permission in App Settings", Toast.LENGTH_LONG).show() }
            launchApp(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$packageName") })
        }
    }

    private fun cycleRingerMode() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val next = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> if (nm.isNotificationPolicyAccessGranted) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        try {
            am.ringerMode = next
            val label = when (next) {
                AudioManager.RINGER_MODE_NORMAL -> "Ringer: Sound 🔊"
                AudioManager.RINGER_MODE_VIBRATE -> "Ringer: Vibrate 📳"
                else -> "Ringer: Silent 🔇"
            }
            handler.post { Toast.makeText(this, label, Toast.LENGTH_SHORT).show() }
        } catch (_: Exception) {
            toggleDnd()
        }
    }

    private fun toggleFlashlight(strengthPercent: Int) {
        setTorch(!isFlashlightOn, strengthPercent)
    }

    private fun setTorch(enable: Boolean, strengthPercent: Int = 100) {
        try {
            val cm = cameraManager ?: (getSystemService(Context.CAMERA_SERVICE) as CameraManager)
            val cameraId = rearFlashCameraId ?: findFlashCameraId(cm) ?: return
            rearFlashCameraId = cameraId

            handler.removeCallbacks(torchAutoOffRunnable)

            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val chars = cm.getCameraCharacteristics(cameraId)
                val maxLevel = chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (maxLevel > 1) {
                    val level = ((strengthPercent * maxLevel) / 100).coerceIn(1, maxLevel)
                    cm.turnOnTorchWithStrengthLevel(cameraId, level)
                } else {
                    cm.setTorchMode(cameraId, true)
                }
            } else {
                cm.setTorchMode(cameraId, enable)
            }

            if (enable && config.torchAutoOffMinutes > 0) {
                handler.postDelayed(torchAutoOffRunnable, config.torchAutoOffMinutes * 60_000L)
            }
        } catch (_: Exception) {}
    }

    private fun checkWriteSettingsAndRun(action: () -> Unit) {
        if (Settings.System.canWrite(this)) {
            try { action() } catch (_: Exception) {}
        } else {
            handler.post { Toast.makeText(this, "Please grant Modify System Settings permission first", Toast.LENGTH_LONG).show() }
            launchApp(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply { data = Uri.parse("package:$packageName") })
        }
    }

    private fun sendMediaKey(keyCode: Int) {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {}
    }

    private fun toggleDnd() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.isNotificationPolicyAccessGranted) {
            if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            } else {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
        } else {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
                handler.post { Toast.makeText(this, "Please grant Do Not Disturb access", Toast.LENGTH_LONG).show() }
            } catch (_: Exception) {
                handler.post { Toast.makeText(this, "DND Settings not available on this device", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun launchApp(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(intent) } catch (_: Exception) {}
    }

    private fun attemptClickClearAll(): Boolean {
        if (!isWaitingToClickClearAll) return false
        val root = rootInActiveWindow ?: return false
        val keywords = listOf("clear all", "close all", "clear", "close", "dismiss all")

        val queue = java.util.ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (!queue.isEmpty()) {
            val node = queue.poll() ?: continue
            val text = node.text?.toString()?.lowercase() ?: ""
            val desc = node.contentDescription?.toString()?.lowercase() ?: ""

            if (keywords.any { text.contains(it) || desc.contains(it) }) {
                val target = if (node.isClickable) node else node.parent?.takeIf { it.isClickable }
                if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    isWaitingToClickClearAll = false
                    handler.post { Toast.makeText(this, "Recent apps cleared", Toast.LENGTH_SHORT).show() }
                    return true
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }
        return false
    }

    private fun performDoomscroll(isUp: Boolean) {
        try {
            val displayMetrics = resources.displayMetrics
            val width = displayMetrics.widthPixels.toFloat()
            val height = displayMetrics.heightPixels.toFloat()

            val fraction = (config.doomscrollDistancePercent / 100f).coerceIn(0.3f, 0.85f)
            val margin = (1f - fraction) / 2f
            val startX = width / 2f
            val startY = if (isUp) height * (1f - margin) else height * margin
            val endY = if (isUp) height * margin else height * (1f - margin)

            val path = android.graphics.Path().apply {
                moveTo(startX, startY)
                lineTo(startX, endY)
            }
            val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(
                path,
                0L,
                config.doomscrollDurationMs
            )
            val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
            dispatchGesture(gesture, null, null)
        } catch (_: Exception) {}
    }
}
