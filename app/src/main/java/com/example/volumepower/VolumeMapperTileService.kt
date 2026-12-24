package risk.tech.volumebuttons

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.preference.PreferenceManager

class VolumeMapperTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        val currentlyEnabled = prefs.getBoolean("master_toggle", false)
        prefs.edit().putBoolean("master_toggle", !currentlyEnabled).apply()
        syncTile()
    }

    private fun syncTile() {
        val tile = qsTile ?: return
        val config = ConfigRepository.loadConfig(this)
        tile.state = if (config.masterToggle) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Volume Mapper"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val profileName = if (config.activeProfileId == MapperConfig.DEFAULT_PROFILE_ID) {
                "Default"
            } else {
                config.profiles.firstOrNull { it.id == config.activeProfileId }?.name ?: "Default"
            }
            tile.subtitle = if (config.masterToggle) "On • $profileName" else "Paused"
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileUpdate(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, VolumeMapperTileService::class.java))
            } catch (_: Exception) {}
        }
    }
}
