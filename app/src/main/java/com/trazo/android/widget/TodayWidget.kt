package com.trazo.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.trazo.android.MainActivity
import com.trazo.android.R
import com.trazo.android.TrazoApp
import com.trazo.android.data.model.SessionView
import com.trazo.android.data.model.WeekView
import com.trazo.android.diagnostics.launchGuarded
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.LocalDate

/** Which session the widget names: the first one still to do from today on, or the first one left behind. */
fun widgetSession(week: WeekView?, today: LocalDate): SessionView? {
    if (week == null || week.locked) return null
    val waiting = week.sessions.filter { it.status == "Planned" && it.log == null }
    val ahead = waiting.filter { s -> s.date != null && s.date >= today.toString() }.minByOrNull { it.date!! }
    return ahead ?: waiting.minByOrNull { it.sequenceIndex }
}

/**
 * The next session on the home screen. It shows only what the phone already keeps: nothing is asked of the server for it, and
 * once the account is signed out there is nothing to show.
 */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launchGuarded(onFailure = { pending.finish() }) {
            refresh(context)
            pending.finish()
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            // Not there yet while the app itself is still starting up.
            val app = context.applicationContext as? TrazoApp ?: return
            val container = runCatching { app.container }.getOrNull() ?: return
            val session = widgetSession(container.plans.cachedWeek(), LocalDate.now())
            val views = RemoteViews(context.packageName, R.layout.widget_today)
            // Set here too, so it is in the language chosen for the app and not in the launcher's.
            views.setTextViewText(R.id.widget_label, context.getString(R.string.widget_name))
            views.setTextViewText(R.id.widget_title, session?.title ?: context.getString(R.string.widget_open))
            views.setViewVisibility(R.id.widget_detail, if (session == null) View.GONE else View.VISIBLE)
            session?.let {
                val date = it.date?.let { d -> com.trazo.android.ui.plan.formatDate(d) }
                views.setTextViewText(
                    R.id.widget_detail,
                    listOfNotNull(date, context.getString(R.string.plan_session_minutes, it.estimatedDurationMinutes)).joinToString(" · ")
                )
            }
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(ids, views)
        }
    }
}
