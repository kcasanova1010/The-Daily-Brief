package com.morningbrief.middletown

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import kotlin.concurrent.thread

class MorningBriefMediumWidget : AppWidgetProvider() {

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MorningBriefMediumWidget::class.java))
            if (ids.isEmpty()) return
            thread {
                // Fetch first: this resolves the current place and updates the cache,
                // so the date line below uses the geocoded city/state.
                val weather = BriefData.fetchOrCachedWeather(context)
                val (_, prioText) = BriefData.getTodayAndPriorities(context)
                val (bNum, bUnit) = BriefData.getBoardingPassDays()
                val cityLabel = BriefData.getCachedPlace(context).cityLabel
                for (id in ids) {
                    val views = RemoteViews(context.packageName, R.layout.widget_medium)
                    views.setTextViewText(R.id.txtMedDate, "${BriefData.formattedTodayDate()} · $cityLabel")
                    val iconRes = when (weather.iconType) {
                        "clear" -> R.drawable.ic_weather_clear
                        "cloudy" -> R.drawable.ic_weather_cloudy
                        "storm" -> R.drawable.ic_weather_storm
                        "snow" -> R.drawable.ic_weather_snow
                        else -> R.drawable.ic_weather_rain
                    }
                    views.setImageViewResource(R.id.imgMedWeather, iconRes)
                    views.setTextViewText(R.id.txtMedWeather, "${weather.tempF}°F ${weather.condition} · H ${weather.highF}° L ${weather.lowF}° · ${weather.precipPct}%")
                    views.setTextViewText(R.id.txtMedPriorities, prioText)
                    views.setTextViewText(R.id.txtMedBoarding, "$bNum $bUnit")
                    mgr.updateAppWidget(id, views)
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAll(context)
    }
}
