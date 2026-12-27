package com.theblankstate.preamble.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WidgetUpdater {
    fun refresh(context: Context) {
        // Skip Glance composition/binder calls when no widget is placed on the launcher.
        val hasWidget = try {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, TaskWidgetReceiver::class.java)).isNotEmpty()
        } catch (_: Exception) {
            true
        }
        if (!hasWidget) return

        CoroutineScope(Dispatchers.Main).launch {
            TaskListWidget().updateAll(context)
        }
    }
}
