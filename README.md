# Agnihotra Buddy v3.1 (Android) — Source Code

Sanitized public source code for **Agnihotra Buddy v3.1** (`app.gahomatherapy.agnihotramitra`), including the standalone on-device sunrise/sunset timing calculation engine.

> **Security Note:** Signing keystores (`.jks`, `.pem`), `local.properties`, `app/google-services.json`, and production Google Maps/Places API keys have been intentionally removed from this repository.

---

## Solar Timing Algorithm

The entire on-device Agnihotra timing calculation lives in a single self-contained Kotlin file with zero external astronomy dependencies:

- **Algorithm:** [`app/src/main/java/app/gahomatherapy/agnihotramitra/util/AgnihotraTimingCalculator.kt`](app/src/main/java/app/gahomatherapy/agnihotramitra/util/AgnihotraTimingCalculator.kt)
- **Unit Tests:** [`app/src/test/java/app/gahomatherapy/agnihotramitra/util/AgnihotraTimingCalculatorTest.kt`](app/src/test/java/app/gahomatherapy/agnihotramitra/util/AgnihotraTimingCalculatorTest.kt)

### Astronomical Definition Used
- **Horizon crossing:** True geometric center of the solar disc at `0°` topocentric altitude
- **Solar horizontal parallax:** Distance-adjusted `8.794" / R` (no atmospheric refraction and no solar semi-diameter adjustment)
- **Ephemeris & precision:** Jean Meeus's iterative solar horizon algorithm (*Astronomical Algorithms*, Ch. 15 & 25) with Terrestrial Time (`ΔT = 69.2s`), annual aberration (`-20.49"`), nutation, 5 convergence iterations, and IEEE-754 64-bit `Double` arithmetic
- **Timezones & polar safety:** Automatic global IANA `ZoneId` DST handling and explicit `cosH0` bounds checks for midnight sun / polar night

---

## Building Locally

To build the Android project yourself, supply your own API credentials:

1. **Google Maps & Places API (New) key:** Replace `YOUR_GOOGLE_MAPS_API_KEY` in:
   - `app/src/main/AndroidManifest.xml`
   - `app/src/main/java/app/gahomatherapy/agnihotramitra/activity/MapsActivity.kt`
   - `app/src/release/res/values/google_maps_api.xml`
2. **Firebase config:** Add your own `app/google-services.json` (or remove the `googleServices` / `firebaseCrashlytics` plugins in `app/build.gradle` if building without Firebase).
3. **Build & run tests:**
   ```bash
   ./gradlew testDebugUnitTest assembleDebug
   ```
   *(Set `ENABLE_LOCAL_TIMING_GENERATION` to `false` in `app/build.gradle` to disable on-device generation.)*

---

## Credits

Original Agnihotra app and timing research credits are preserved inside the app's About screen (`app/src/main/res/layout/dialogaboutus.xml`).
