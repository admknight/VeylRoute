package com.admknight.veylroute

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** The tile opens the same consent/stop confirmation as the app; it never bypasses consent. */
class QuickConnectTile : TileService() {
    companion object {
        const val ACTION_CONNECT = "com.admknight.veylroute.TILE_CONNECT"
        const val ACTION_STOP = "com.admknight.veylroute.TILE_STOP"
        fun refresh(context: Context) {
            runCatching { TileService.requestListeningState(context, ComponentName(context, QuickConnectTile::class.java)) }
            ConnectWidget.refresh(context)
        }
    }
    override fun onStartListening() {
        super.onStartListening()
        val phase = SessionState.status.value.phase
        qsTile?.apply {
            state = if (phase == Phase.STOPPING) Tile.STATE_UNAVAILABLE else if (phase in setOf(Phase.STARTING, Phase.TEST_ROUTING, Phase.BLOCKED)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VeylRoute Nexus"
            subtitle = when (phase) {
                Phase.STARTING -> "Connecting"; Phase.TEST_ROUTING -> if (BuildConfig.PUBLIC_DISTRIBUTION || BuildConfig.QUALIFIED_RELEASE) "Connected through Tor" else "Tor routing (test)"
                Phase.BLOCKED -> "Interrupted"; Phase.STOPPING -> "Disconnecting"
                Phase.ERROR -> "Not connected"; Phase.IDLE -> "Unprotected"
            }
            updateTile()
        }
    }
    override fun onClick() {
        super.onClick()
        val phase = SessionState.status.value.phase
        if (phase == Phase.STOPPING) return
        val intent = Intent(this, MainActivity::class.java).setAction(if (SessionState.status.value.active) ACTION_STOP else ACTION_CONNECT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 4831, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
