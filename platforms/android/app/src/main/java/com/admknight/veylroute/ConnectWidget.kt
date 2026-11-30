package com.admknight.veylroute

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen widget showing the connection state. Like the Quick Settings tile it only opens
 * the app's own connect or disconnect confirmation; it never starts the VPN by itself.
 */
class ConnectWidget : AppWidgetProvider() {
    companion object {
        fun refresh(context: Context) = runCatching {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ConnectWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context))
        }

        private fun views(context: Context): RemoteViews {
            val phase = SessionState.status.value.phase
            val state = StateColors.state(phase)
            val label = when (phase) {
                Phase.IDLE -> "UNPROTECTED"; Phase.STARTING -> "CONNECTING"; Phase.TEST_ROUTING -> "CONNECTED"
                Phase.BLOCKED -> "INTERRUPTED"; Phase.STOPPING -> "DISCONNECTING"; Phase.ERROR -> "NOT CONNECTED"
            }
            val active = SessionState.status.value.active
            val action = when (phase) { Phase.STOPPING -> "Stopping…"; Phase.STARTING -> "Tap to cancel"; else -> if (active) "Tap to disconnect" else "Tap to connect" }
            val intent = Intent(context, MainActivity::class.java)
                .setAction(if (active) QuickConnectTile.ACTION_STOP else QuickConnectTile.ACTION_CONNECT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(context, 4832, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            return RemoteViews(context.packageName, R.layout.widget_connect).apply {
                setTextViewText(R.id.widget_state, label)
                setTextColor(R.id.widget_state, StateColors.argb(state, true).toInt())
                setTextViewText(R.id.widget_action, action)
                if (phase != Phase.STOPPING) setOnClickPendingIntent(R.id.widget_root, pending)
            }
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context))
    }
}
