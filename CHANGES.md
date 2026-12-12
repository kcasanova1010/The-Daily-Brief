# The Daily Brief — v2.0 Redesign (prepared locally, NOT yet pushed)

Prepared from repo `kcasanova1010/Morning-Brief-Widget` at main SHA `984c815`.
All files below are complete replacements (not diffs), stored in this folder at
their repo-relative paths. Nothing has been pushed to GitHub — a separate step
does that with Kevin's approval.

## ⚠️ Read first: the one-time reinstall

v1.0 was signed by GitHub Actions with an **ephemeral** debug key (each CI run
generates a new one). v2.0 is signed with the new **fixed** keystore, which is a
different signature — so Android will refuse to install v2.0 over v1.0.
**One-time cost:** uninstall the old app once (this removes the home-screen
widgets and the app's cached data), then install v2.0 and re-add the widgets.
From v2.0 onward, every build uses the same fixed key and installs cleanly over
the previous one. There is no way around this first hop; it is the price of
fixing the signing problem permanently.

## Files changed

### `app/src/main/java/com/morningbrief/middletown/BriefData.kt` (major rewrite)
- **Location-aware weather:** new `resolvePlace()` — uses the framework
  `LocationManager.getLastKnownLocation` (NETWORK then GPS, freshest fix; no
  Play Services dependency). Persists lat/lon/timestamp/city in
  SharedPreferences; re-resolves when the cached fix is >3 h old or the device
  moved >10 km. Fallback chain: fresh fix → cached fix → Middletown
  (39.5151, −84.3983). Reverse-geocodes with `android.location.Geocoder` to a
  "CITY, STATE" label (uppercase) for the masthead.
- Weather URL now uses the resolved lat/lon and `timezone=auto` (was hardcoded
  Middletown coordinates + `America/New_York`).
- Weather cache is tagged with the rounded lat/lon + city it belongs to and is
  only reused when the tag matches the current place — Middletown weather can
  no longer be silently presented in Franklin (or anywhere else).
- Timeouts tightened to 5 s connect + 5 s read (~10 s worst case, was 10 + 10).
- **Timezone:** every `ZoneId.of("America/New_York")` replaced with
  `ZoneId.systemDefault()` — date, "today", countdowns, and boarding-pass day
  counts now follow the traveler (this matters most during the Taiwan trip).
- **Languages:** each language now has **3 phrase sets × 3 phrases** (Set A =
  the original phrases, field order normalized to
  English — romanization — characters; Set B = food/night-market & transport;
  Set C = shopping/prices & polite phrases), rotating by day-of-year, so the
  phrases change daily. Mandarin uses pinyin with tone marks + Traditional
  Chinese characters; Japanese includes romaji; German/Spanish plain.
- **Calendar:** today's events now show start times ("9:00 AM · Title");
  all-day events show without a time.
- **Countdowns:** the expired UC decisions countdown (Dec 9, 2026) is removed.
  Countdowns are now Taiwan departure (Dec 15, 2026) and Hannover training
  (Mar 31, 2027); a date that has passed drops out instead of clamping at 0,
  and when both have passed the countdown text is simply empty.
- **Ticker:** items are built from live data — current-place weather summary,
  next upcoming calendar event, Taiwan trip status, Hannover countdown — and
  no longer duplicate the countdown lines verbatim.
- Boarding pass: route "Middletown → Taoyuan" and the Dec 15–28 "Day N of 14"
  logic kept; after the trip it reads "— / TRIP COMPLETE" instead of "0 days".

### `app/src/main/java/com/morningbrief/middletown/MorningBriefLargeWidget.kt`
- **Instant taps:** language ‹ › and ticker taps now re-render **immediately
  from cached data** (`renderCached`), then kick off a background weather
  refresh that pushes a second update only if the weather or place changed.
  Taps no longer wait on a network fetch.
- Scheduled updates (`onUpdate`) advance the ticker by one item as well as
  refreshing.
- Masthead dateline is now set from code (`R.id.txtCity`) with the geocoded
  city/state.
- Language phrases come from the new daily-rotating sets.

### `app/src/main/java/com/morningbrief/middletown/MorningBriefMediumWidget.kt`
- Date line uses the geocoded city/state (was hardcoded " · MIDDLETOWN, OH").

### `app/src/main/java/com/morningbrief/middletown/MainActivity.kt`
- Rebranded to "The Daily Brief" (serif bold title, paper/ink brand colors).
- New **"Use My Location for Weather"** button mirroring the calendar
  permission flow (request code 102); the subtitle explains location is used
  only for local weather and that Middletown is the fallback.

### `app/src/main/AndroidManifest.xml`
- App label → "The Daily Brief"; widget receiver labels → "The Daily Brief
  (Large 4x4)" / "The Daily Brief (Medium)".
- Added `ACCESS_COARSE_LOCATION` permission (coarse is plenty for weather).
- Package/applicationId unchanged: `com.morningbrief.middletown` — on purpose,
  so the app identity (and, from v2.0 on, clean overwrite installs) is kept.

### `app/src/main/res/layout/widget_large.xml`
- Masthead "The Daily Brief" at 27 sp serif bold with letterspacing.
- Dateline TextView given `android:id="@+id/txtCity"` so code can set it.
- Newspaper redesign: 16 dp horizontal padding, 8–10 dp section spacing,
  section headers 10.5 sp **ink** with letterspacing (red no longer used for
  every header), "■" glyph prefixes removed, body text floor 11.5–12 sp.
- `maxLines` + ellipsize added: Today 3, Priorities 3, language phrases 5 —
  long content can no longer crush the boarding pass/ticker.
- Weather row: icon 30 dp, temperature 17 sp serif.
- Language ‹ › buttons are now 40 dp × 40 dp with a selectable pill background
  (`@drawable/bg_lang_btn`); language card padding 10 dp.
- Boarding pass: route 14 sp, meta line now "8 travelers + driver"; the red
  day-count numeral (22 sp) is the section's single accent.
- Overnight Mail views remain `gone` — there is still no on-device mail data
  source and no content is faked.

### `app/src/main/res/layout/widget_medium.xml`
- Masthead "The Daily Brief" at 19 sp; date line 10.5 sp; weather icon 24 dp,
  weather text 12 sp; priorities 11.5 sp with line cap.

### `app/src/main/res/xml/widget_large_info.xml` / `widget_medium_info.xml`
- Added `android:description` ("The Daily Brief — …"). Widget *labels* live on
  the manifest receivers (that's where Android reads them) and were updated
  there; `updatePeriodMillis` stays 1800000.

### `app/src/main/res/drawable/bg_boarding_pass.xml`
- Fill changed from cream `#FBF8F1` to white `#FFFFFF` (same 1.5 dp ink stroke)
  so the strip reads as a ticket against the paper background.

### `app/src/main/res/drawable/bg_lang_btn.xml` (NEW)
- Selector for the language arrows: cream pill with border, warm highlight
  when pressed.

### `app/src/main/res/drawable/ic_weather_clear.xml`
- Sun now has rays (was a plain orange circle). Other weather icons unchanged.

### `app/build.gradle.kts`
- `versionCode` 1 → **2**, `versionName` "1.0" → **"2.0"**.
- New `signingConfigs.stableDebug` used by the debug build type, pointing at
  `app/debug.keystore` (see Signing below).

### `app/debug.keystore` (NEW, binary)
- Fixed signing key: alias `androiddebugkey`, store/key password `android`
  (the standard Android debug credentials), RSA 2048, ~10-year validity.
- `keytool` was not available on this machine, so the keystore was generated
  with OpenSSL as a **PKCS12** keystore; the Gradle signing config therefore
  sets `storeType = "PKCS12"`. Functionally equivalent for signing.
- **This file must be pushed to the repo along with the code.** The Gradle
  config references it; a CI build without it will fail. Committing a debug
  key is deliberate here: this is a personal sideloaded app, and a stable
  signature matters more than this key's secrecy.

### `.github/workflows/build-apk.yml` — NO CHANGE NEEDED
- The workflow runs `gradle assembleDebug`, which automatically picks up the
  `stableDebug` signing config from `app/build.gradle.kts`. The workflow file
  in this folder is intentionally absent (unchanged).

## Not done / limitations
- **Not compile-tested.** No JDK/Gradle/Android SDK exists on this machine, so
  the Kotlin and resources were checked by inspection (XML well-formedness
  verified programmatically; brace/paren balance verified) but the first real
  compile is the GitHub Actions run after the push. Treat that first build as
  a verification step.
- Language state is still global (shared across widget instances), as before —
  per-instance state was skipped per the brief.
- No audio/TTS for phrases (was out of scope; still a possible phase 2 via a
  tap-triggered service).
- Overnight Mail still has no data source and stays hidden.
- Location uses the *last-known* fix only (no active location updates), to
  keep the zero-dependency, battery-friendly design. If the phone hasn't
  produced a fix in a while, the widget may briefly show the previous place
  until another app/system component obtains a fresh fix; the 3 h / 10 km
  re-resolve rules bound the staleness.
- `android:description` in the widget info XML is an API 31+ attribute; it is
  ignored on older versions (minSdk is 26) and the manifest receiver labels
  carry the name everywhere.
