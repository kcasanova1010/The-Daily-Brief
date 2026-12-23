package com.morningbrief.middletown

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import kotlin.concurrent.thread

class MorningBriefLargeWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_LANG_PREV = "com.morningbrief.middletown.ACTION_LANG_PREV"
        const val ACTION_LANG_NEXT = "com.morningbrief.middletown.ACTION_LANG_NEXT"
        const val ACTION_LANG_SET = "com.morningbrief.middletown.ACTION_LANG_SET"
        const val ACTION_TICKER_NEXT = "com.morningbrief.middletown.ACTION_TICKER_NEXT"
        const val ACTION_LANG_REFRESH = "com.morningbrief.middletown.ACTION_LANG_REFRESH"
        const val ACTION_REFRESH = "com.morningbrief.middletown.ACTION_REFRESH"
        const val EXTRA_LANG_INDEX = "com.morningbrief.middletown.EXTRA_LANG_INDEX"

        private val TAB_LABELS = listOf("Mandarin", "Japanese", "German", "Spanish")
        private const val INK = "#1A1917"

        /** Full refresh: fetch fresh weather, then render. Used by manual refresh and permission grants. */
        fun updateAll(context: Context) {
            if (!hasWidgets(context)) return
            thread {
                val weather = BriefData.fetchOrCachedWeather(context)
                render(context, weather)
            }
        }

        /** Scheduled refresh: advance the ticker, fetch fresh weather, then render. */
        fun updateAllScheduled(context: Context) {
            BriefData.setTickerIndex(context, BriefData.getTickerIndex(context) + 1)
            updateAll(context)
        }

        /**
         * Instant render from cached data only — no network. Used by language and
         * ticker taps so the widget responds immediately.
         */
        fun renderCached(context: Context) {
            if (!hasWidgets(context)) return
            thread {
                render(context, BriefData.cachedWeather(context))
            }
        }

        /**
         * Background weather refresh after an instant render. Pushes a second
         * update only if the weather or the resolved place actually changed.
         */
        fun refreshWeatherInBackground(context: Context) {
            thread {
                val before = BriefData.cachedWeather(context)
                val labelBefore = BriefData.getCachedPlace(context).cityLabel
                val after = BriefData.fetchOrCachedWeather(context)
                val labelAfter = BriefData.getCachedPlace(context).cityLabel
                if (after != before || labelAfter != labelBefore) {
                    render(context, after)
                }
            }
        }

        private fun hasWidgets(context: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(context)
            return mgr.getAppWidgetIds(ComponentName(context, MorningBriefLargeWidget::class.java)).isNotEmpty()
        }

        private fun render(context: Context, weather: WeatherState) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, MorningBriefLargeWidget::class.java))
            if (ids.isEmpty()) return
            val events = BriefData.getTodayEvents(context)
            val (_, prioText) = BriefData.getTodayAndPriorities(context)
            for (id in ids) {
                val views = buildViews(context, weather, events, prioText)
                mgr.updateAppWidget(id, views)
            }
        }

        private fun buildViews(
            context: Context,
            weather: WeatherState,
            events: List<Pair<String, String>>,
            prioText: String
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_large)
            views.setTextViewText(R.id.txtUpdated, "Updated ${BriefData.formattedNowTime()}")
            views.setTextViewText(R.id.txtDate, BriefData.formattedTodayDate())
            views.setTextViewText(R.id.txtCity, BriefData.getCachedPlace(context).cityLabel)

            val iconRes = when (weather.iconType) {
                "clear" -> R.drawable.ic_weather_clear
                "cloudy" -> R.drawable.ic_weather_cloudy
                "storm" -> R.drawable.ic_weather_storm
                "snow" -> R.drawable.ic_weather_snow
                else -> R.drawable.ic_weather_rain
            }
            views.setImageViewResource(R.id.imgWeather, iconRes)
            val washRes = when (weather.iconType) {
                "clear" -> R.drawable.bg_wash_clear
                "cloudy" -> R.drawable.bg_wash_cloudy
                "storm" -> R.drawable.bg_wash_storm
                "snow" -> R.drawable.bg_wash_snow
                else -> R.drawable.bg_wash_rain
            }
            views.setInt(R.id.weatherRow, "setBackgroundResource", washRes)
            views.setTextViewText(R.id.txtWeatherTemp, "${weather.tempF}°F ${weather.condition}")
            views.setTextViewText(
                R.id.txtWeatherMeta,
                "H ${weather.highF}° L ${weather.lowF}° · ${weather.precipPct}% · Feels ${weather.feelsLikeF}° · ${weather.wind}"
            )

            // TODAY — Space-style two-column rows: title left, time right.
            val rowIds = listOf(R.id.eventRow1, R.id.eventRow2, R.id.eventRow3, R.id.eventRow4)
            val titleIds = listOf(R.id.txtEventTitle1, R.id.txtEventTitle2, R.id.txtEventTitle3, R.id.txtEventTitle4)
            val timeIds = listOf(R.id.txtEventTime1, R.id.txtEventTime2, R.id.txtEventTime3, R.id.txtEventTime4)
            val shown: List<Pair<String, String>> = when {
                events.size <= 4 -> events
                else -> events.take(3) + ("${events.size - 3} more events today" to "")
            }
            for (i in rowIds.indices) {
                val ev = shown.getOrNull(i)
                if (ev == null) {
                    views.setViewVisibility(rowIds[i], View.GONE)
                } else {
                    views.setViewVisibility(rowIds[i], View.VISIBLE)
                    views.setTextViewText(titleIds[i], ev.first)
                    views.setTextViewText(timeIds[i], ev.second)
                }
            }

            views.setTextViewText(R.id.txtPriorities, prioText)

            // LANGUAGES — tabs name the language; the faded flag is the card backdrop.
            val langIdx = BriefData.getLangIndex(context)
            val lang = BriefData.LANGUAGES[langIdx]
            val cardRes = when (langIdx) {
                1 -> R.drawable.bg_langflag_jp
                2 -> R.drawable.bg_langflag_de
                3 -> R.drawable.bg_langflag_es
                else -> R.drawable.bg_langflag_tw
            }
            views.setInt(R.id.langCard, "setBackgroundResource", cardRes)

            val tabIds = listOf(R.id.tabLang0, R.id.tabLang1, R.id.tabLang2, R.id.tabLang3)
            val tabTextIds = listOf(R.id.tabLangText0, R.id.tabLangText1, R.id.tabLangText2, R.id.tabLangText3)
            val tabBarIds = listOf(R.id.tabLangBar0, R.id.tabLangBar1, R.id.tabLangBar2, R.id.tabLangBar3)
            for (i in TAB_LABELS.indices) {
                views.setOnClickPendingIntent(tabIds[i], langSetIntent(context, i, 21 + i))
                if (i == langIdx) {
                    val styled = SpannableString(TAB_LABELS[i]).apply {
                        setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                        setSpan(ForegroundColorSpan(Color.parseColor(INK)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                    views.setTextViewText(tabTextIds[i], styled)
                    views.setInt(tabBarIds[i], "setBackgroundResource", R.drawable.bg_tab_active)
                } else {
                    views.setTextViewText(tabTextIds[i], TAB_LABELS[i])
                    views.setInt(tabBarIds[i], "setBackgroundResource", R.drawable.bg_tab_inactive)
                }
            }

            // Phrases — native script is the hero line, then romanization, then English.
            val phrases = BriefData.todaysPhraseList(context)
            val nativeIds = listOf(R.id.txtPhraseNative1, R.id.txtPhraseNative2, R.id.txtPhraseNative3)
            val romajiIds = listOf(R.id.txtPhraseRomaji1, R.id.txtPhraseRomaji2, R.id.txtPhraseRomaji3)
            val englishIds = listOf(R.id.txtPhraseEnglish1, R.id.txtPhraseEnglish2, R.id.txtPhraseEnglish3)
            val speakIds = listOf(R.id.btnSpeak1, R.id.btnSpeak2, R.id.btnSpeak3)
            for (i in nativeIds.indices) {
                val line = phrases.getOrNull(i).orEmpty()
                val parts = BriefData.phraseParts(line)
                views.setTextViewText(nativeIds[i], parts.native)
                if (parts.romanization.isNullOrBlank()) {
                    views.setViewVisibility(romajiIds[i], View.GONE)
                } else {
                    views.setViewVisibility(romajiIds[i], View.VISIBLE)
                    views.setTextViewText(romajiIds[i], parts.romanization)
                }
                views.setTextViewText(englishIds[i], parts.english)
                if (line.isNotEmpty()) {
                    views.setOnClickPendingIntent(
                        speakIds[i],
                        speakIntent(context, BriefData.speakableText(line), lang, 11 + i)
                    )
                }
            }

            val tomorrow = BriefData.getTomorrowLine(context)
            val tomorrowStyled = SpannableString("TOMORROW  $tomorrow").apply {
                setSpan(StyleSpan(Typeface.BOLD), 0, "TOMORROW".length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            views.setTextViewText(R.id.txtTomorrow, tomorrowStyled)

            val (bNum, bUnit) = BriefData.getBoardingPassDays()
            views.setTextViewText(R.id.txtBoardingDays, bNum)
            views.setTextViewText(R.id.txtBoardingUnit, bUnit)

            val (tText, tCount) = BriefData.getTickerItem(context)
            views.setTextViewText(R.id.txtTicker, tText)
            views.setTextViewText(R.id.txtTickerCount, tCount)

            views.setOnClickPendingIntent(R.id.tickerBar, broadcastIntent(context, ACTION_TICKER_NEXT, 3))
            views.setOnClickPendingIntent(R.id.weatherRow, broadcastIntent(context, ACTION_REFRESH, 4))
            views.setOnClickPendingIntent(R.id.btnLangRefresh, broadcastIntent(context, ACTION_LANG_REFRESH, 31))
            return views
        }

        private fun broadcastIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, MorningBriefLargeWidget::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun langSetIntent(context: Context, idx: Int, reqCode: Int): PendingIntent {
            val intent = Intent(context, MorningBriefLargeWidget::class.java).apply {
                action = ACTION_LANG_SET
                putExtra(EXTRA_LANG_INDEX, idx)
            }
            return PendingIntent.getBroadcast(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** Tap-to-speak: launches the invisible SpeakActivity with the native text. */
        private fun speakIntent(context: Context, text: String, lang: LangPack, reqCode: Int): PendingIntent {
            val intent = Intent(context, SpeakActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                putExtra(SpeakActivity.EXTRA_TEXT, text)
                putExtra(SpeakActivity.EXTRA_LOCALE, lang.localeTag)
                putExtra(SpeakActivity.EXTRA_LANG_TITLE, lang.title)
            }
            return PendingIntent.getActivity(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllScheduled(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_LANG_PREV -> {
                BriefData.setLangIndex(context, BriefData.getLangIndex(context) - 1)
                renderCached(context)
                refreshWeatherInBackground(context)
            }
            ACTION_LANG_NEXT -> {
                BriefData.setLangIndex(context, BriefData.getLangIndex(context) + 1)
                renderCached(context)
                refreshWeatherInBackground(context)
            }
            ACTION_LANG_SET -> {
                val idx = intent.getIntExtra(EXTRA_LANG_INDEX, BriefData.getLangIndex(context))
                BriefData.setLangIndex(context, idx)
                renderCached(context)
                refreshWeatherInBackground(context)
            }
            ACTION_LANG_REFRESH -> {
                // "I've learned these" — advance ONLY the current language.
                BriefData.advanceLangSet(context)
                renderCached(context)
                refreshWeatherInBackground(context)
            }
            ACTION_TICKER_NEXT -> {
                BriefData.setTickerIndex(context, BriefData.getTickerIndex(context) + 1)
                renderCached(context)
                refreshWeatherInBackground(context)
            }
            ACTION_REFRESH -> updateAll(context)
        }
    }
}
