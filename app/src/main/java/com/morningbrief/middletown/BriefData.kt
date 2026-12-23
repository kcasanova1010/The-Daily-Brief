package com.morningbrief.middletown

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class WeatherState(
    val tempF: Int,
    val condition: String,
    val iconType: String,
    val highF: Int,
    val lowF: Int,
    val precipPct: Int,
    val feelsLikeF: Int,
    val wind: String
)

data class LangPack(
    val title: String,
    val localeTag: String,
    val sets: List<String>
) {
    /** The phrase set for a given day-of-year; rotates daily. */
    fun phrasesForDay(dayOfYear: Int): String = sets[((dayOfYear % sets.size) + sets.size) % sets.size]

    /** Today's phrases as individual lines, one per row / speaker button. */
    fun phraseListForDay(dayOfYear: Int): List<String> =
        phrasesForDay(dayOfYear).split("\n").map { it.trim() }.filter { it.isNotEmpty() }
}

data class PhraseParts(
    val english: String,
    val romanization: String?,
    val native: String
)

data class ResolvedPlace(
    val lat: Double,
    val lon: Double,
    val cityLabel: String
)

object BriefData {
    private const val PREFS = "morning_brief_prefs"

    // Home base — used only as the fallback when no device location is available.
    private const val HOME_LAT = 39.5151
    private const val HOME_LON = -84.3983
    private const val HOME_LABEL = "MIDDLETOWN, OHIO"
    private val HOME_PLACE = ResolvedPlace(HOME_LAT, HOME_LON, HOME_LABEL)

    private const val LOC_MAX_AGE_MS = 3L * 60L * 60L * 1000L // re-resolve after 3 hours
    private const val LOC_MOVE_THRESHOLD_M = 10_000f           // or after moving 10 km
    private const val LAST_KNOWN_FRESH_MS = 60L * 60L * 1000L // last-known fixes older than 1 h are not trusted

    val LANGUAGES = listOf(
        LangPack(
            "Mandarin (Traditional)",
            "zh-TW",
            listOf(
                // Set A — everyday basics
                "Excuse me, where is the restroom? — Qǐngwèn, xǐshǒujiān zài nǎlǐ? — 請問，洗手間在哪裡？\n" +
                "I'd like a bowl of beef noodles, not too spicy. — Wǒ xiǎng diǎn yī fèn niúròu miàn, bù yào tài là. — 我想點一份牛肉麵，不要太辣。\n" +
                "May we sit by the window if there's a seat? — Rúguǒ yǒu kòngwèi, wǒmen kěyǐ zuò kào chuāng de wèizi ma? — 如果有空位，我們可以坐靠窗的位子嗎？",
                // Set B — food & night markets
                "How much is this? — Zhège duōshǎo qián? — 這個多少錢？\n" +
                "Not spicy, thank you. — Bú là, xièxie. — 不辣，謝謝。\n" +
                "One bubble tea, half sugar, less ice. — Yì bēi zhēnzhū nǎichá, bàn táng, shǎo bīng. — 一杯珍珠奶茶，半糖，少冰。",
                // Set C — transport, shopping & polite phrases
                "Please take us to this address. — Qǐng dài wǒmen qù zhège dìzhǐ. — 請帶我們去這個地址。\n" +
                "Can you make it a little cheaper? — Kěyǐ piányi yìdiǎn ma? — 可以便宜一點嗎？\n" +
                "Thank you, it was delicious! — Xièxie, hěn hǎochī! — 謝謝，很好吃！",
                // Set D — trains & stations
                "Which platform does the train to Taichung leave from? — Qù Táizhōng de huǒchē zài dì jǐ yuètái? — 去台中的火車在第幾月台？\n" +
                "Eight tickets, please. — Qǐng gěi wǒ bā zhāng piào. — 請給我八張票。\n" +
                "How long does the trip take? — Xūyào duō jiǔ cái huì dào? — 需要多久才會到？",
                // Set E — hotel
                "We have a reservation under the name Casanova. — Wǒmen yǒu yùdìng, xìng Casanova. — 我們有預訂，姓 Casanova。\n" +
                "Could we have two more towels, please? — Kěyǐ zài gěi wǒmen liǎng tiáo máojīn ma? — 可以再給我們兩條毛巾嗎？\n" +
                "What time is breakfast? — Zǎocān jǐ diǎn kāishǐ? — 早餐幾點開始？"
            )
        ),
        LangPack(
            "Japanese",
            "ja-JP",
            listOf(
                // Set A — everyday basics
                "Excuse me, which way is the station? — Sumimasen, eki wa dochira desu ka. — すみません、駅はどちらですか。\n" +
                "One recommended dish, please. — Osusume no ryōri o hitotsu onegaishimasu. — おすすめの料理を一つお願いします。\n" +
                "The train seems to be running a little late, so please go on ahead. — Densha ga sukoshi okurete iru yō na node, saki ni itte kudasai. — 電車が少し遅れているようなので、先に行ってください。",
                // Set B — transport
                "Where is the ticket gate? — Kaisatsuguchi wa doko desu ka. — 改札口はどこですか。\n" +
                "Two tickets, please. — Kippu o nimai onegaishimasu. — 切符を二枚お願いします。\n" +
                "Is this the train for the airport? — Kore wa kūkō-yuki no densha desu ka. — これは空港行きの電車ですか。",
                // Set C — shopping & polite phrases
                "How much is this? — Kore wa ikura desu ka. — これはいくらですか。\n" +
                "Just looking, thank you. — Mite iru dake desu, arigatō. — 見ているだけです、ありがとう。\n" +
                "Could we have some water, please? — Omizu o onegaishimasu. — お水をお願いします。",
                // Set D — hotel
                "We have a reservation under the name Casanova. — Casanova no namae de yoyaku ga arimasu. — カサノバの名前で予約があります。\n" +
                "What time is breakfast? — Chōshoku wa nanji kara desu ka. — 朝食は何時からですか。\n" +
                "Could we leave our bags here until noon? — Nimotsu o shōgo made azukatte moraemasu ka. — 荷物を正午まで預かってもらえますか。",
                // Set E — directions
                "Is it within walking distance? — Aruku kyori desu ka. — 歩く距離ですか。\n" +
                "Please stop here. — Koko de tomete kudasai. — ここで止めてください。\n" +
                "We're a little lost — could you help us? — Sukoshi michi ni mayotte imasu — tasukete moraemasu ka. — 少し道に迷っています。助けてもらえますか。"
            )
        ),
        LangPack(
            "German",
            "de-DE",
            listOf(
                // Set A — everyday basics
                "Excuse me, how do I get to the main train station? — Entschuldigung, wie komme ich zum Hauptbahnhof?\n" +
                "I'd like a coffee to go, please. — Ich hätte gern einen Kaffee zum Mitnehmen, bitte.\n" +
                "Could you let me know as soon as the train arrives? — Könnten Sie mir bitte Bescheid sagen, sobald der Zug einfährt?",
                // Set B — travel & transport
                "Which platform does the train to Hannover leave from? — Von welchem Gleis fährt der Zug nach Hannover ab?\n" +
                "A table for two, please. — Einen Tisch für zwei, bitte.\n" +
                "Could you speak a little more slowly, please? — Könnten Sie bitte etwas langsamer sprechen?",
                // Set C — shopping & polite phrases
                "How much does this cost? — Was kostet das?\n" +
                "I'm just looking, thank you. — Ich schaue mich nur um, danke.\n" +
                "The check, please. — Die Rechnung, bitte.",
                // Set D — hotel
                "We have a reservation under the name Casanova. — Wir haben eine Reservierung auf den Namen Casanova.\n" +
                "What time is breakfast? — Ab wann gibt es Frühstück?\n" +
                "Could we have two more towels, please? — Könnten wir bitte zwei weitere Handtücher haben?",
                // Set E — directions
                "Is it far from here? — Ist es weit von hier?\n" +
                "Please stop here, thank you. — Bitte halten Sie hier an, danke.\n" +
                "We're a little lost — can you help us? — Wir haben uns ein bisschen verirrt — können Sie uns helfen?"
            )
        ),
        LangPack(
            "Spanish",
            "es-ES",
            listOf(
                // Set A — everyday basics
                "Excuse me, where is the bus stop? — Disculpe, ¿dónde está la parada de autobús?\n" +
                "Could you bring us the check when you have a moment? — ¿Nos podría traer la cuenta cuando tenga un momento?\n" +
                "If there's no table inside, we'd prefer the patio. — Si no hay mesa adentro, preferimos sentarnos en la terraza.",
                // Set B — travel & food
                "Where is the nearest train station? — ¿Dónde está la estación de tren más cercana?\n" +
                "A table for eight, please — we're a big family. — Una mesa para ocho, por favor; somos una familia grande.\n" +
                "Does this dish have peanuts? — ¿Este plato tiene cacahuetes?",
                // Set C — shopping & polite phrases
                "How much is it? — ¿Cuánto cuesta?\n" +
                "Can you lower the price a little? — ¿Puede bajar un poco el precio?\n" +
                "Thank you very much, everything was delicious. — Muchas gracias, todo estaba delicioso.",
                // Set D — hotel
                "We have a reservation under the name Casanova. — Tenemos una reserva a nombre de Casanova.\n" +
                "What time is breakfast? — ¿A qué hora es el desayuno?\n" +
                "Could we have two more towels, please? — ¿Nos podría traer dos toallas más, por favor?",
                // Set E — directions
                "Is it far from here? — ¿Está lejos de aquí?\n" +
                "Please stop here, thank you. — Pare aquí, por favor. Gracias.\n" +
                "We're a little lost — can you help us? — Estamos un poco perdidos, ¿nos puede ayudar?"
            )
        )
    )

    fun getLangIndex(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("lang_idx", 0)

    fun setLangIndex(context: Context, idx: Int) {
        val norm = ((idx % LANGUAGES.size) + LANGUAGES.size) % LANGUAGES.size
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("lang_idx", norm).apply()
    }

    /** Per-language advance offset: how many extra sets this language has been
     *  pushed forward by its "I've learned these" button. Independent per
     *  language, so plowing through one never disturbs the others. */
    fun getLangOffset(context: Context, idx: Int): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("lang_offset_$idx", 0)

    fun advanceLangSet(context: Context) {
        val idx = getLangIndex(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt("lang_offset_$idx", getLangOffset(context, idx) + 1).apply()
    }

    /** Effective rotation day for the selected language: the calendar day plus
     *  however far the learner has pushed this language forward. */
    private fun effectiveDay(context: Context): Int =
        LocalDate.now(ZoneId.systemDefault()).dayOfYear + getLangOffset(context, getLangIndex(context))

    /** Today's phrases for the currently selected language (rotates by day-of-year). */
    fun todaysPhrases(context: Context): String {
        val pack = LANGUAGES[getLangIndex(context)]
        return pack.phrasesForDay(effectiveDay(context))
    }

    /** Today's phrases as a list — one entry per phrase row in the large widget. */
    fun todaysPhraseList(context: Context): List<String> {
        val pack = LANGUAGES[getLangIndex(context)]
        return pack.phraseListForDay(effectiveDay(context))
    }

    /** BCP-47 tag of the currently selected language, for text-to-speech. */
    fun todaysLocaleTag(context: Context): String = LANGUAGES[getLangIndex(context)].localeTag

    /**
     * The part of a phrase line the TTS engine should say out loud: the native
     * rendering, which is always the last " — "-separated segment
     * (English — romanization — native, or English — native).
     */
    fun speakableText(phraseLine: String): String =
        phraseLine.substringAfterLast(" — ").trim().ifEmpty { phraseLine.trim() }

    /**
     * Split a phrase line into its display parts for the Space-style stacked
     * layout: native script is the hero line, romanization second (Mandarin /
     * Japanese only), English last.
     */
    fun phraseParts(phraseLine: String): PhraseParts {
        val parts = phraseLine.split(" \u2014 ").map { it.trim() }
        return when {
            parts.size >= 3 -> PhraseParts(
                english = parts.first(),
                romanization = parts.subList(1, parts.size - 1).joinToString(" \u2014 "),
                native = parts.last()
            )
            parts.size == 2 -> PhraseParts(english = parts[0], romanization = null, native = parts[1])
            else -> PhraseParts(english = "", romanization = null, native = phraseLine.trim())
        }
    }

    fun getTickerIndex(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("ticker_idx", 0)

    fun setTickerIndex(context: Context, idx: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("ticker_idx", idx).apply()
    }

    // ------------------------------------------------------------------
    // Location
    // ------------------------------------------------------------------

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** The last resolved place (or home) without touching location services. Safe for instant renders. */
    fun getCachedPlace(context: Context): ResolvedPlace {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains("loc_lat")) return HOME_PLACE
        val lat = prefs.getFloat("loc_lat", HOME_LAT.toFloat()).toDouble()
        val lon = prefs.getFloat("loc_lon", HOME_LON.toFloat()).toDouble()
        val city = prefs.getString("loc_city", HOME_LABEL) ?: HOME_LABEL
        return ResolvedPlace(lat, lon, city)
    }

    /**
     * Resolve the device's current place.
     *
     * v2.4 fix: the old version only read the *last-known* location, which on
     * modern phones is written by Google's fused provider (Maps, Uber) into a
     * different slot than the NETWORK/GPS providers expose — so after a flight
     * the freshest last-known could stay stuck on the departure city forever,
     * and the old code re-stamped it as current on every refresh. Now:
     * 1. Actively request one fresh fix (network, then GPS) with a timeout.
     * 2. Otherwise accept a last-known fix only if it is under an hour old.
     * 3. Otherwise keep the cached place WITHOUT re-stamping its timestamp.
     * Call from a background thread (geocoding + fix wait can block).
     */
    fun resolvePlace(context: Context): ResolvedPlace {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cachedTs = prefs.getLong("loc_ts", 0L)
        val hasCached = prefs.contains("loc_lat") && cachedTs > 0L
        val cached = if (hasCached) getCachedPlace(context) else null

        if (hasLocationPermission(context)) {
            val active = fusedFix(context) ?: activeFix(context)
            if (active != null) {
                val moved = cached == null ||
                    distanceMeters(active.latitude, active.longitude, cached.lat, cached.lon) > LOC_MOVE_THRESHOLD_M
                val stale = cached == null ||
                    (System.currentTimeMillis() - cachedTs) > LOC_MAX_AGE_MS
                // A recycled fix (providers sometimes hand back the previous
                // location dressed as "current") must not re-stamp the cache:
                // that would make a stale place look freshly confirmed forever.
                if (!moved && active.time <= cachedTs + 60_000L) {
                    return cached!!
                }
                if (moved || stale) {
                    val city = reverseGeocode(context, active.latitude, active.longitude)
                        ?: cached?.cityLabel
                        ?: HOME_LABEL
                    savePlace(prefs, active.latitude, active.longitude, city)
                    return ResolvedPlace(active.latitude, active.longitude, city)
                }
                return cached!!
            }
            val lastKnown = freshestLastKnownFix(context)
            // Passive fixes are real fixes other apps (Maps, Uber) already paid for;
            // trust them a little longer than our own providers' last-known values.
            val lastKnownAllowedMs = if (lastKnown?.provider == LocationManager.PASSIVE_PROVIDER) {
                3L * 60L * 60L * 1000L
            } else {
                LAST_KNOWN_FRESH_MS
            }
            if (lastKnown != null &&
                System.currentTimeMillis() - lastKnown.time <= lastKnownAllowedMs
            ) {
                if (cached == null ||
                    distanceMeters(lastKnown.latitude, lastKnown.longitude, cached.lat, cached.lon) > LOC_MOVE_THRESHOLD_M
                ) {
                    val city = reverseGeocode(context, lastKnown.latitude, lastKnown.longitude)
                        ?: cached?.cityLabel
                        ?: HOME_LABEL
                    savePlace(prefs, lastKnown.latitude, lastKnown.longitude, city)
                    return ResolvedPlace(lastKnown.latitude, lastKnown.longitude, city)
                }
                return cached!!
            }
        }
        return cached ?: HOME_PLACE
    }

    private fun savePlace(prefs: android.content.SharedPreferences, lat: Double, lon: Double, city: String) {
        prefs.edit()
            .putFloat("loc_lat", lat.toFloat())
            .putFloat("loc_lon", lon.toFloat())
            .putLong("loc_ts", System.currentTimeMillis())
            .putString("loc_city", city)
            .apply()
    }

    /**
     * Google's fused location — the same engine Maps and Uber use, and the fix
     * Play Services maintains on its own. Its lastLocation is checked first
     * (trusted up to 30 min old); otherwise a fresh balanced-power fix is
     * requested with a 20s window. Null on any failure; callers fall back.
     */
    private fun fusedFix(context: Context): Location? {
        return try {
            val client = com.google.android.gms.location.LocationServices
                .getFusedLocationProviderClient(context)
            val direct = java.util.concurrent.Executor { it.run() }
            val lastLatch = CountDownLatch(1)
            val lastHolder = arrayOfNulls<Location>(1)
            client.lastLocation
                .addOnSuccessListener(direct) { loc -> lastHolder[0] = loc; lastLatch.countDown() }
                .addOnFailureListener(direct) { lastLatch.countDown() }
            lastLatch.await(5, TimeUnit.SECONDS)
            val last = lastHolder[0]
            if (last != null && System.currentTimeMillis() - last.time <= 30L * 60L * 1000L) {
                return last
            }
            val cts = com.google.android.gms.tasks.CancellationTokenSource()
            val latch = CountDownLatch(1)
            val holder = arrayOfNulls<Location>(1)
            client.getCurrentLocation(
                com.google.android.gms.location.Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                cts.token
            )
                .addOnSuccessListener(direct) { loc -> holder[0] = loc; latch.countDown() }
                .addOnFailureListener(direct) { latch.countDown() }
            if (!latch.await(20, TimeUnit.SECONDS)) cts.cancel()
            holder[0] ?: last
        } catch (_: Exception) {
            null
        }
    }

    /** One actively-requested fix: network provider first (fast, works indoors), GPS second.
     *  Timeouts are generous (12s / 15s): a mountain valley or a homestay interior is
     *  the hardest case, and a 6s GPS cold start rarely lands in time. */
    private fun activeFix(context: Context): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val attempts = listOf(
            LocationManager.NETWORK_PROVIDER to 12L,
            LocationManager.GPS_PROVIDER to 15L
        )
        for ((provider, timeoutS) in attempts) {
            val fix = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    currentLocationModern(lm, provider, timeoutS)
                } else {
                    currentLocationLegacy(lm, provider, timeoutS)
                }
            } catch (_: Exception) {
                null
            }
            if (fix != null) return fix
        }
        return null
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun currentLocationModern(lm: LocationManager, provider: String, timeoutS: Long): Location? {
        val latch = CountDownLatch(1)
        val holder = arrayOfNulls<Location>(1)
        lm.getCurrentLocation(provider, null, Executor { it.run() }) { loc ->
            holder[0] = loc
            latch.countDown()
        }
        latch.await(timeoutS, TimeUnit.SECONDS)
        return holder[0]
    }

    private fun currentLocationLegacy(lm: LocationManager, provider: String, timeoutS: Long): Location? {
        val latch = CountDownLatch(1)
        val holder = arrayOfNulls<Location>(1)
        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                holder[0] = loc
                latch.countDown()
            }

            override fun onStatusChanged(p: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(p: String) {}
            override fun onProviderDisabled(p: String) {
                latch.countDown()
            }
        }
        lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        latch.await(timeoutS, TimeUnit.SECONDS)
        try {
            lm.removeUpdates(listener)
        } catch (_: Exception) {
        }
        return holder[0]
    }

    private fun freshestLastKnownFix(context: Context): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val network = try { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) } catch (_: Exception) { null }
            val gps = try { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) } catch (_: Exception) { null }
            val passive = try { lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) } catch (_: Exception) { null }
            listOfNotNull(network, gps, passive).maxByOrNull { it.time }
        } catch (_: Exception) {
            null
        }
    }

    private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val out = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, out)
        return out[0]
    }

    private fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
        return try {
            @Suppress("DEPRECATION")
            val results = Geocoder(context, Locale.US).getFromLocation(lat, lon, 1)
            val addr = results?.firstOrNull() ?: return null
            val city = addr.locality ?: addr.subAdminArea ?: return null
            val state = addr.adminArea
            if (state.isNullOrBlank()) city.uppercase(Locale.US)
            else "${city.uppercase(Locale.US)}, ${state.uppercase(Locale.US)}"
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // Weather
    // ------------------------------------------------------------------

    private fun rounded(value: Double): Double = (value * 100).roundToInt() / 100.0

    /** Weather from the on-device cache, used only if the cache belongs to [place]. */
    fun cachedWeather(context: Context, place: ResolvedPlace = getCachedPlace(context)): WeatherState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val tagLat = prefs.getFloat("w_lat", Float.NaN).toDouble()
        val tagLon = prefs.getFloat("w_lon", Float.NaN).toDouble()
        val tagMatches = !tagLat.isNaN() && !tagLon.isNaN() &&
            rounded(tagLat) == rounded(place.lat) && rounded(tagLon) == rounded(place.lon)
        if (!tagMatches) {
            // Cache belongs to another place (or was never written): neutral defaults.
            return WeatherState(57, "Showers", "rain", 66, 52, 48, 59, "13 mph")
        }
        return WeatherState(
            tempF = prefs.getInt("w_temp", 57),
            condition = prefs.getString("w_cond", "Showers") ?: "Showers",
            iconType = prefs.getString("w_icon", "rain") ?: "rain",
            highF = prefs.getInt("w_high", 66),
            lowF = prefs.getInt("w_low", 52),
            precipPct = prefs.getInt("w_precip", 48),
            feelsLikeF = prefs.getInt("w_feels", 59),
            wind = prefs.getString("w_wind", "13 mph") ?: "13 mph"
        )
    }

    fun fetchOrCachedWeather(context: Context): WeatherState {
        val place = resolvePlace(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fallback = cachedWeather(context, place)
        return try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
                    "&current=temperature_2m,apparent_temperature,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
                    "&temperature_unit=fahrenheit&wind_speed_unit=mph&timezone=auto"
            )
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) return fallback
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val cur = json.getJSONObject("current")
            val daily = json.getJSONObject("daily")
            val code = cur.getInt("weather_code")
            val (cond, icon) = mapWmoCode(code)
            val tomorrowCodes = daily.getJSONArray("weather_code")
            val (tomorrowCond, _) = mapWmoCode(tomorrowCodes.getInt(1))
            val tomorrowHigh = daily.getJSONArray("temperature_2m_max").getDouble(1).roundToInt()
            val tomorrowLow = daily.getJSONArray("temperature_2m_min").getDouble(1).roundToInt()
            val updated = WeatherState(
                tempF = cur.getDouble("temperature_2m").roundToInt(),
                condition = cond,
                iconType = icon,
                highF = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt(),
                lowF = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt(),
                precipPct = daily.getJSONArray("precipitation_probability_max").getInt(0),
                feelsLikeF = cur.getDouble("apparent_temperature").roundToInt(),
                wind = "${cur.getDouble("wind_speed_10m").roundToInt()} mph"
            )
            prefs.edit()
                .putInt("w_temp", updated.tempF)
                .putString("w_cond", updated.condition)
                .putString("w_icon", updated.iconType)
                .putInt("w_high", updated.highF)
                .putInt("w_low", updated.lowF)
                .putInt("w_precip", updated.precipPct)
                .putInt("w_feels", updated.feelsLikeF)
                .putString("w_wind", updated.wind)
                .putString("w_tmr_cond", tomorrowCond)
                .putInt("w_tmr_high", tomorrowHigh)
                .putInt("w_tmr_low", tomorrowLow)
                .putFloat("w_lat", place.lat.toFloat())
                .putFloat("w_lon", place.lon.toFloat())
                .putString("w_city", place.cityLabel)
                .apply()
            updated
        } catch (_: Exception) {
            fallback
        }
    }

    private fun mapWmoCode(code: Int): Pair<String, String> = when (code) {
        0, 1 -> "Clear" to "clear"
        2, 3, 45, 48 -> "Cloudy" to "cloudy"
        71, 73, 75, 77, 85, 86 -> "Snow" to "snow"
        95, 96, 99 -> "Storm" to "storm"
        else -> "Showers" to "rain"
    }

    // ------------------------------------------------------------------
    // Calendar
    // ------------------------------------------------------------------

    fun getTodayAndPriorities(context: Context): Pair<String, String> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return "Allow calendar access to see today's events." to
                "Allow calendar access to see upcoming events."
        }

        return try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val startMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val endTodayMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val endFiveMs = today.plusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()

            val todayList = mutableListOf<String>()
            val upcomingList = mutableListOf<String>()

            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(startMs.toString())
                .appendPath(endFiveMs.toString())
                .build()

            val proj = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY
            )

            context.contentResolver.query(
                uri, proj, null, null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
                val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
                while (c.moveToNext()) {
                    val title = c.getString(0) ?: continue
                    val begin = c.getLong(1)
                    val allDay = c.getInt(2) == 1
                    val evZoned = java.time.Instant.ofEpochMilli(begin).atZone(zone)
                    val evDate = evZoned.toLocalDate()

                    if (begin < endTodayMs) {
                        todayList.add(
                            if (allDay) "• $title"
                            else "${evZoned.format(timeFmt)} · $title"
                        )
                    } else if (upcomingList.size < 3) {
                        upcomingList.add(
                            "${upcomingList.size + 1}. $title — ${evDate.format(dateFmt)}"
                        )
                    }
                }
            }

            val todayText = if (todayList.isEmpty()) {
                "No calendar events today."
            } else {
                todayList.joinToString("\n")
            }

            val upcomingText = if (upcomingList.isEmpty()) {
                "No upcoming calendar events."
            } else {
                upcomingList.joinToString("\n")
            }

            todayText to upcomingText
        } catch (_: Exception) {
            "Calendar unavailable." to "Calendar unavailable."
        }
    }

    /**
     * Today's events as (title, timeLabel) pairs for the Space-style
     * two-column rows in the large widget. Time label is a range for timed
     * events, "All day" for all-day events.
     */
    fun getTodayEvents(context: Context): List<Pair<String, String>> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return listOf("Allow calendar access to see today's events." to "")
        }
        return try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val startMs = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(startMs.toString())
                .appendPath(endMs.toString())
                .build()
            val proj = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY
            )
            val out = mutableListOf<Pair<String, String>>()
            context.contentResolver.query(
                uri, proj, null, null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
                while (c.moveToNext()) {
                    val title = c.getString(0) ?: continue
                    val begin = c.getLong(1)
                    val end = c.getLong(2)
                    val allDay = c.getInt(3) == 1
                    val label = if (allDay) {
                        "All day"
                    } else {
                        val b = java.time.Instant.ofEpochMilli(begin).atZone(zone).format(timeFmt)
                        val e = java.time.Instant.ofEpochMilli(end).atZone(zone).format(timeFmt)
                        if (end > begin) "$b \u2013 $e" else b
                    }
                    out.add(title to label)
                }
            }
            if (out.isEmpty()) listOf("No calendar events today." to "") else out
        } catch (_: Exception) {
            listOf("Calendar unavailable." to "")
        }
    }

    /** One-line description of the next upcoming event, or null if none / no permission. */
    fun getNextEventLine(context: Context): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val zone = ZoneId.systemDefault()
            val nowMs = System.currentTimeMillis()
            val endMs = LocalDate.now(zone).plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(nowMs.toString())
                .appendPath(endMs.toString())
                .build()
            val proj = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END
            )
            context.contentResolver.query(
                uri, proj, null, null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0) ?: continue
                    val begin = c.getLong(1)
                    val end = c.getLong(2)
                    if (end <= nowMs) continue // already over (e.g. yesterday's stay block)
                    return@use if (begin <= nowMs) {
                        val endText = java.time.Instant.ofEpochMilli(end).atZone(zone)
                            .format(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.US))
                        "Now: $title — until $endText"
                    } else {
                        val whenText = java.time.Instant.ofEpochMilli(begin).atZone(zone)
                            .format(DateTimeFormatter.ofPattern("EEE, MMM d · h:mm a", Locale.US))
                        "Next up: $title — $whenText"
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------
    // Boarding pass, countdowns, ticker
    // ------------------------------------------------------------------

    fun getBoardingPassDays(): Pair<String, String> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val depart = LocalDate.of(2026, 12, 15)
        val daysToGo = ChronoUnit.DAYS.between(today, depart)
        return when {
            daysToGo > 0 -> daysToGo.toString() to "DAYS TO GO"
            daysToGo in -13..0 -> "Day ${(-daysToGo + 1)}" to "OF 14"
            else -> "—" to "TRIP COMPLETE"
        }
    }

    /** Upcoming countdowns only; a date that has passed drops out instead of clamping at 0. */
    fun getCountdownItems(): List<Pair<String, Long>> {
        val today = LocalDate.now(ZoneId.systemDefault())
        val items = mutableListOf<Pair<String, Long>>()
        val taiwanDays = ChronoUnit.DAYS.between(today, LocalDate.of(2026, 12, 15))
        if (taiwanDays > 0) items.add("Taiwan \u00b7 Dec 15" to taiwanDays)
        val hannoverDays = ChronoUnit.DAYS.between(today, LocalDate.of(2027, 3, 31))
        if (hannoverDays > 0) items.add("Hannover \u00b7 Mar 31" to hannoverDays)
        return items
    }

    fun getAllCountdownsText(): String =
        getCountdownItems().joinToString("  ·  ") { (label, days) -> "$label: $days days" }

    /**
     * Ticker items are built from live data (weather, next event, trip status)
     * so the ticker never just repeats the countdown section verbatim.
     */
    /** "Rain 68°/57° · First up: Yilan day trip, 9:00 AM" — cached forecast + calendar. */
    fun getTomorrowLine(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cond = prefs.getString("w_tmr_cond", null)
        val weatherPart = if (cond != null) {
            "$cond ${prefs.getInt("w_tmr_high", 0)}°/${prefs.getInt("w_tmr_low", 0)}°"
        } else {
            "Forecast pending"
        }
        val first = getTomorrowFirstEvent(context)
        return if (first != null) "$weatherPart · First up: $first" else "$weatherPart · Nothing scheduled tomorrow"
    }

    /** First event on tomorrow's calendar as "Title, h:mm a" (or "Title, all day"), else null. */
    fun getTomorrowFirstEvent(context: Context): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val zone = ZoneId.systemDefault()
            val tomorrow = LocalDate.now(zone).plusDays(1)
            val startMs = tomorrow.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = tomorrow.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(startMs.toString())
                .appendPath(endMs.toString())
                .build()
            val proj = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY
            )
            val found = mutableListOf<Triple<String, Long, Boolean>>()
            context.contentResolver.query(
                uri, proj, null, null, "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val title = c.getString(0) ?: continue
                    found.add(Triple(title, c.getLong(1), c.getInt(2) == 1))
                }
            }
            // A stay that began days ago and merely spans tomorrow is not "first up";
            // prefer the first event that actually begins tomorrow.
            val pick = found.firstOrNull { it.second in startMs until endMs } ?: found.firstOrNull()
            pick?.let { (title, begin, allDay) ->
                if (allDay) {
                    "$title, all day"
                } else {
                    val t = java.time.Instant.ofEpochMilli(begin).atZone(zone)
                        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
                    "$title, $t"
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getTickerItems(context: Context): List<String> {
        val items = mutableListOf<String>()
        val place = getCachedPlace(context)
        val w = cachedWeather(context, place)
        items.add("${place.cityLabel} — ${w.tempF}°F ${w.condition} · H ${w.highF}° L ${w.lowF}° · ${w.precipPct}% precip")
        getNextEventLine(context)?.let { items.add(it) }
        // While away from home, keep home time in the cycle; countdowns live
        // on the boarding pass (trip days) and in the Space, not here.
        val homeZone = ZoneId.of("America/New_York")
        if (ZoneId.systemDefault() != homeZone) {
            val homeTime = LocalTime.now(homeZone)
                .format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
            items.add("Back home in Middletown: $homeTime")
        }
        return items
    }

    fun getTickerItem(context: Context): Pair<String, String> {
        val items = getTickerItems(context)
        if (items.isEmpty()) return "" to ""
        val idx = ((getTickerIndex(context) % items.size) + items.size) % items.size
        return items[idx] to "${idx + 1} / ${items.size}"
    }

    fun formattedNowTime(): String =
        LocalTime.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))

    fun formattedTodayDate(): String =
        LocalDate.now(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US))
}
