package com.gztproject.airlibre.widget

import com.gztproject.airlibre.AirApp
import com.gztproject.airlibre.MainActivity
import com.gztproject.airlibre.R
import com.gztproject.airlibre.ResourcePhrasebook
import com.gztproject.airlibre.core.AirLevel
import com.gztproject.airlibre.core.WidgetLine
import com.gztproject.airlibre.core.decodeWidgetLines
import com.gztproject.airlibre.core.encodeWidgetLines
import com.gztproject.airlibre.core.widgetFreshness
import com.gztproject.airlibre.data.AppSettings

import android.app.PendingIntent
import android.text.format.DateFormat
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.util.Locale

class AirWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Android asks for a drawing when the widget is added and after a restart. Only the
        // controller knows whether the stored reading is still current.
        val current = (context.applicationContext as? AirApp)?.controller?.readingsCurrent() ?: false
        val views = renderStoredWidget(context, current)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, views)
        }
    }

    companion object {
        /** Stores and draws new [lines]. [current] is false for a reading that is no longer live. */
        fun publish(context: Context, lines: List<WidgetLine>, updatedAtMillis: Long, current: Boolean) {
            context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE).edit {
                putString(AppSettings.KEY_WIDGET_LINES, encodeWidgetLines(lines))
                putLong(AppSettings.KEY_WIDGET_UPDATED, updatedAtMillis)
            }
            draw(context) { renderWidget(context, lines, updatedAtMillis, current) }
        }

        /** Draws the stored lines again, so the status line says whether they are still [current]. */
        fun refresh(context: Context, current: Boolean) {
            draw(context) { renderStoredWidget(context, current) }
        }

        private fun draw(context: Context, render: () -> RemoteViews) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AirWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = render()
            for (id in ids) manager.updateAppWidget(id, views)
        }
    }
}

/** The color of a level's line as a resource, so that dark mode gets the lighter set in values-night. */
@ColorRes
private fun AirLevel.widgetColorRes(): Int = when (this) {
    AirLevel.GOOD -> R.color.widget_level_good
    AirLevel.FAIR -> R.color.widget_level_fair
    AirLevel.MODERATE -> R.color.widget_level_moderate
    AirLevel.POOR -> R.color.widget_level_poor
    AirLevel.VERY_POOR -> R.color.widget_level_very_poor
    AirLevel.EXTREMELY_POOR -> R.color.widget_level_extremely_poor
    AirLevel.UNKNOWN -> R.color.widget_text_secondary
}

private fun RemoteViews.setTextColorResource(context: Context, viewId: Int, @ColorRes color: Int) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // The launcher resolves the resource each time it draws, so a switch to dark mode shows at once.
        setColor(viewId, "setTextColor", color)
    } else {
        // Android 10 and 11 take a number only: right for the theme of this moment. The app draws
        // the widget again when the system theme changes, see AirApp.
        setTextColor(viewId, ContextCompat.getColor(context, color))
    }
}

internal fun renderStoredWidget(context: Context, current: Boolean): RemoteViews {
    val prefs = context.getSharedPreferences(AppSettings.PREFS, Context.MODE_PRIVATE)
    val updated = prefs.getLong(AppSettings.KEY_WIDGET_UPDATED, 0L).takeIf { it > 0L }
    return renderWidget(context, decodeWidgetLines(prefs.getString(AppSettings.KEY_WIDGET_LINES, null)), updated, current)
}

internal fun renderWidget(context: Context, lines: List<WidgetLine>, updatedAtMillis: Long?, current: Boolean): RemoteViews {
    val views = RemoteViews(context.packageName, R.layout.air_widget)
    views.setTextViewText(
        R.id.widget_status,
        widgetFreshness(
            updatedAtMillis,
            System.currentTimeMillis(),
            current,
            ResourcePhrasebook(context.resources),
            Locale.getDefault(),
            use24Hour = DateFormat.is24HourFormat(context),
        ),
    )
    val shown = lines.ifEmpty {
        listOf(WidgetLine("Atmotube", "—", context.getString(R.string.widget_connect_readings), AirLevel.UNKNOWN))
    }
    val rows = intArrayOf(R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4, R.id.widget_row_5)
    val labels = intArrayOf(R.id.widget_label_0, R.id.widget_label_1, R.id.widget_label_2, R.id.widget_label_3, R.id.widget_label_4, R.id.widget_label_5)
    val values = intArrayOf(R.id.widget_value_0, R.id.widget_value_1, R.id.widget_value_2, R.id.widget_value_3, R.id.widget_value_4, R.id.widget_value_5)
    val details = intArrayOf(R.id.widget_detail_0, R.id.widget_detail_1, R.id.widget_detail_2, R.id.widget_detail_3, R.id.widget_detail_4, R.id.widget_detail_5)
    for (index in rows.indices) {
        val line = shown.getOrNull(index)
        if (line == null) {
            views.setViewVisibility(rows[index], View.GONE)
        } else {
            views.setViewVisibility(rows[index], View.VISIBLE)
            views.setTextViewText(labels[index], line.label)
            views.setTextViewText(values[index], line.value)
            views.setTextViewText(details[index], line.detail)
            views.setTextColorResource(context, details[index], line.level.widgetColorRes())
        }
    }
    val open = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    views.setOnClickPendingIntent(R.id.widget_root, open)
    return views
}
