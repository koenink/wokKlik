package dev.freedive

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews

internal fun widgetIntent(context: Context, entry: QuickEntry): PendingIntent {
    val intent = quickComposeIntent(context).setAction(entry.action)
    // Request zero belongs to the Quick Settings tile.
    return PendingIntent.getActivity(context, entry.ordinal + 1, intent, PendingIntent.FLAG_IMMUTABLE)
}

internal fun commandWidgetViews(context: Context) = RemoteViews(context.packageName, R.layout.command_widget).apply {
    setOnClickPendingIntent(R.id.widget_compose, widgetIntent(context, QuickEntry.COMPOSE))
    setOnClickPendingIntent(R.id.widget_timer, widgetIntent(context, QuickEntry.TIMER))
    setOnClickPendingIntent(R.id.widget_place, widgetIntent(context, QuickEntry.PLACE))
    setOnClickPendingIntent(R.id.widget_catalog, widgetIntent(context, QuickEntry.CATALOG))
}

class CommandWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetManager.updateAppWidget(appWidgetIds, commandWidgetViews(context))
    }
}
