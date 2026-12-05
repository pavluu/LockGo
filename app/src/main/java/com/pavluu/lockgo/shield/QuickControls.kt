// SPDX-License-Identifier: GPL-3.0-or-later
package com.pavluu.lockgo.shield

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.pavluu.lockgo.R
import com.pavluu.lockgo.localizedText
import com.pavluu.lockgo.lockGo

class LockGoTileService : TileService() {
    override fun onStartListening() {
        lockGo.shield.recoverQuietRule()
        val active = lockGo.shield.session.value != null
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            subtitle = if (active) localizedText(R.string.phone_on_loan) else localizedText(R.string.lend_phone)
            updateTile()
        }
    }

    override fun onClick() {
        unlockAndRun {
            val intent = Intent(this, ShieldActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 20, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            } else {
                collapseBeforeAndroid14(intent)
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun collapseBeforeAndroid14(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    companion object {
        fun refresh(context: Context) {
            requestListeningState(context, ComponentName(context, LockGoTileService::class.java))
        }
    }
}

class LockGoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context, manager, ids)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            update(context, manager, manager.getAppWidgetIds(ComponentName(context, LockGoWidget::class.java)))
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val active = context.lockGo.shield.session.value != null
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(R.id.widget_action, if (active) context.localizedText(R.string.widget_turn_off) else context.localizedText(R.string.widget_turn_on))
            views.setOnClickPendingIntent(R.id.widget_action,
                PendingIntent.getActivity(context, 22,
                    Intent(context, ShieldActionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            manager.updateAppWidget(ids, views)
        }
    }
}
