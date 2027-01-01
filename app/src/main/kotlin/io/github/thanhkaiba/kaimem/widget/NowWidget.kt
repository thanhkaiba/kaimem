package io.github.thanhkaiba.kaimem.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.thanhkaiba.kaimem.KaiMemApp
import io.github.thanhkaiba.kaimem.MainActivity
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.logic.NowPicker

/** Home screen widget: the one task for now, and the two ways to write something down. */
class NowWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
        // A widget was placed or restored: its own refresh alarm has to be set.
        (context.applicationContext as KaiMemApp).reminders.scheduleNext()
    }

    override fun onDisabled(context: Context) {
        (context.applicationContext as KaiMemApp).reminders.scheduleNext()
    }

    companion object {
        fun placed(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return manager.getAppWidgetIds(ComponentName(context, NowWidget::class.java)).isNotEmpty()
        }

        /** Redraws every placed widget from the current data. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, NowWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val app = context.applicationContext as KaiMemApp
            val pick = NowPicker.pick(app.repo.data.value.tasks, app.repo.now())
            val views = RemoteViews(context.packageName, R.layout.widget_now)
            views.setTextViewText(R.id.widget_title, pick?.task?.title ?: context.getString(R.string.widget_empty))
            views.setOnClickPendingIntent(R.id.widget_root, open(context, MainActivity.OPEN_NOW, 1))
            views.setOnClickPendingIntent(R.id.widget_scan, open(context, MainActivity.OPEN_SCAN, 2))
            views.setOnClickPendingIntent(R.id.widget_quick, open(context, MainActivity.OPEN_QUICK, 3))
            manager.updateAppWidget(ids, views)
        }

        private fun open(context: Context, what: String, requestCode: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN, what)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(
                context,
                100 + requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
    }
}
