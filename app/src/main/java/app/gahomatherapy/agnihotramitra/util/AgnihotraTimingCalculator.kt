package app.gahomatherapy.agnihotramitra.util

import app.gahomatherapy.agnihotramitra.model.Entrydate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

/**
 * Computes Agnihotra sunrise and sunset timings locally on-device using
 * Jean Meeus's iterative solar horizon algorithm (Astronomical Algorithms, Ch. 15 & 25).
 *
 * Calibrated to homatherapie.de's Agnihotra definition:
 * - True geometric center of the solar disc at 0 deg topocentric altitude
 * - Solar horizontal parallax included (8.794" / R)
 * - No atmospheric refraction and no solar semi-diameter adjustment
 */
object AgnihotraTimingCalculator {

    private const val DELTA_T_SECONDS = 69.2
    private const val SOLAR_PARALLAX_ARCSEC = 8.794
    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)

    data class DailyTimings(
        val sunrise: String?,
        val sunset: String?
    )

    private data class SolarPosition(
        val raDeg: Double,
        val decRad: Double,
        val radiusAu: Double
    )

    /**
     * Generates up to 301 days (dayOffset 0..300) of [Entrydate] records starting at [startDate].
     * Days without a valid sunrise or sunset (e.g., polar midnight sun / polar night) are skipped.
     */
    fun generate301Days(
        locationId: Int,
        lat: Double,
        lon: Double,
        timezoneId: String,
        startDate: LocalDate = LocalDate.now(resolveZoneId(timezoneId))
    ): List<Entrydate> {
        return generateDays(
            locationId = locationId,
            lat = lat,
            lon = lon,
            timezoneId = timezoneId,
            startOffsetDays = 0,
            endOffsetDays = 300,
            baseDate = startDate
        )
    }

    /**
     * Generates a full leap year plus yesterday buffer (dayOffset -1..366, up to 368 days)
     * so cross-timezone locations always include local "today" and avoid premature 300-day expiry.
     */
    fun generateFullYearDays(
        locationId: Int,
        lat: Double,
        lon: Double,
        timezoneId: String,
        baseDate: LocalDate = LocalDate.now(resolveZoneId(timezoneId))
    ): List<Entrydate> {
        return generateDays(
            locationId = locationId,
            lat = lat,
            lon = lon,
            timezoneId = timezoneId,
            startOffsetDays = -1,
            endOffsetDays = 366,
            baseDate = baseDate
        )
    }

    fun generateDays(
        locationId: Int,
        lat: Double,
        lon: Double,
        timezoneId: String,
        startOffsetDays: Int,
        endOffsetDays: Int,
        baseDate: LocalDate = LocalDate.now(resolveZoneId(timezoneId))
    ): List<Entrydate> {
        val zoneId = resolveZoneId(timezoneId)
        val capacity = (endOffsetDays - startOffsetDays + 1).coerceAtLeast(0)
        val entries = ArrayList<Entrydate>(capacity)

        for (offset in startOffsetDays..endOffsetDays) {
            val date = baseDate.plusDays(offset.toLong())
            val timings = calculateForDate(date, lat, lon, zoneId)
            if (timings.sunrise != null && timings.sunset != null) {
                entries.add(
                    Entrydate(
                        locationId = locationId,
                        date = date.format(DATE_FORMATTER),
                        sunrise = timings.sunrise,
                        sunset = timings.sunset
                    )
                )
            }
        }
        return entries
    }

    /**
     * Calculates local Agnihotra sunrise and sunset ("HH:mm:ss") for a given [date] and [zoneId].
     */
    fun calculateForDate(
        date: LocalDate,
        lat: Double,
        lon: Double,
        zoneId: ZoneId
    ): DailyTimings {
        val rise = calculateEvent(date, lat, lon, zoneId, isSunrise = true)
        val set = calculateEvent(date, lat, lon, zoneId, isSunrise = false)
        return DailyTimings(sunrise = rise, sunset = set)
    }

    private fun calculateEvent(
        date: LocalDate,
        lat: Double,
        lon: Double,
        zoneId: ZoneId,
        isSunrise: Boolean
    ): String? {
        val jd0 = julianDay0h(date.year, date.monthValue, date.dayOfMonth)
        val latRad = Math.toRadians(lat)

        // Anchor the UT day shift so mVal lands on the requested local calendar date
        val noonInstant = date.atTime(12, 0).atZone(zoneId).toInstant()
        val approxTzHours = zoneId.rules.getOffset(noonInstant).totalSeconds / 3600.0
        val approxUtHours = (if (isSunrise) 6.0 else 18.0) - approxTzHours
        val dayShift = floor(approxUtHours / 24.0)
        val jdBase = jd0 + dayShift

        val tBase = (jdBase - 2451545.0) / 36525.0
        val thetaBase = normalizeDeg(
            100.46061837 + 36000.770053608 * tBase + 0.000387933 * tBase * tBase -
                (tBase * tBase * tBase) / 38710000.0
        )

        val sun0 = sunApparentPosition(jdBase + DELTA_T_SECONDS / 86400.0)
        val h0Init = SOLAR_PARALLAX_ARCSEC / (3600.0 * sun0.radiusAu)
        val cosH0 = (sin(Math.toRadians(h0Init)) - sin(latRad) * sin(sun0.decRad)) /
            (cos(latRad) * cos(sun0.decRad))

        // Polar day or polar night: solar center does not cross the horizon
        if (cosH0 < -1.0 || cosH0 > 1.0 || cosH0.isNaN()) {
            return null
        }

        val h0Deg = Math.toDegrees(acos(cosH0))
        var mVal = (sun0.raDeg - lon - thetaBase) / 360.0
        mVal = mod1(if (isSunrise) mVal - h0Deg / 360.0 else mVal + h0Deg / 360.0)

        // Keep mVal aligned to the target local date before refining
        val preOffsetHours = offsetHoursAtJd(jd0, dayShift + mVal, zoneId)
        val localDayPos = dayShift + mVal + preOffsetHours / 24.0
        if (localDayPos < 0.0) {
            mVal += 1.0
        } else if (localDayPos >= 1.0) {
            mVal -= 1.0
        }

        // Five iterative refinements (converges to sub-millisecond accuracy)
        for (iter in 0 until 5) {
            val sun = sunApparentPosition(jdBase + mVal + DELTA_T_SECONDS / 86400.0)
            val h0 = SOLAR_PARALLAX_ARCSEC / (3600.0 * sun.radiusAu)
            val theta = normalizeDeg(thetaBase + 360.98564736629 * mVal)
            var hourAngle = normalizeDeg(theta + lon - sun.raDeg)
            if (hourAngle > 180.0) hourAngle -= 360.0

            val sinH = sin(latRad) * sin(sun.decRad) +
                cos(latRad) * cos(sun.decRad) * cos(Math.toRadians(hourAngle))
            val h = Math.toDegrees(asin(sinH.coerceIn(-1.0, 1.0)))
            val denom = 360.0 * cos(sun.decRad) * cos(latRad) * sin(Math.toRadians(hourAngle))
            if (abs(denom) < 1e-12) return null
            mVal += (h - h0) / denom
        }

        val finalOffsetHours = offsetHoursAtJd(jd0, dayShift + mVal, zoneId)
        val localSecondsRaw = ((dayShift + mVal) * 86400.0 + finalOffsetHours * 3600.0).roundToLong()
        val localSeconds = ((localSecondsRaw % 86400L) + 86400L) % 86400L

        val hh = localSeconds / 3600L
        val mm = (localSeconds % 3600L) / 60L
        val ss = localSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hh, mm, ss)
    }

    private fun sunApparentPosition(jde: Double): SolarPosition {
        val t = (jde - 2451545.0) / 36525.0
        val l0 = normalizeDeg(280.46646 + t * (36000.76983 + 0.0003032 * t))
        val m = normalizeDeg(357.52911 + t * (35999.05029 - 0.0001537 * t))
        val mRad = Math.toRadians(m)

        val c = (1.914602 - t * (0.004817 + 0.000014 * t)) * sin(mRad) +
            (0.019993 - 0.000101 * t) * sin(2.0 * mRad) +
            0.000289 * sin(3.0 * mRad)

        val e = 0.016708634 - t * (0.000042037 + 0.0000001267 * t)
        val trueAnomalyRad = mRad + Math.toRadians(c)
        val radiusAu = (1.000001018 * (1.0 - e * e)) / (1.0 + e * cos(trueAnomalyRad))

        val omegaDeg = 125.04 - 1934.136 * t
        val omegaRad = Math.toRadians(omegaDeg)
        val appLongDeg = l0 + c - 0.00569 - 0.00478 * sin(omegaRad)

        val eps0 = 23.0 + (26.0 + (21.448 - t * (46.815 + t * (0.00059 - 0.001813 * t))) / 60.0) / 60.0
        val epsDeg = eps0 + 0.00256 * cos(omegaRad)

        val lamRad = Math.toRadians(appLongDeg)
        val epsRad = Math.toRadians(epsDeg)

        val raDeg = normalizeDeg(Math.toDegrees(atan2(cos(epsRad) * sin(lamRad), cos(lamRad))))
        val decRad = asin(sin(epsRad) * sin(lamRad))
        return SolarPosition(raDeg = raDeg, decRad = decRad, radiusAu = radiusAu)
    }

    private fun offsetHoursAtJd(jd0: Double, daysFromJd0: Double, zoneId: ZoneId): Double {
        // JD 2440587.5 = 1970-01-01T00:00:00Z
        val unixSeconds = ((jd0 + daysFromJd0 - 2440587.5) * 86400.0).roundToLong()
        val instant = Instant.ofEpochSecond(unixSeconds)
        return zoneId.rules.getOffset(instant).totalSeconds / 3600.0
    }

    private fun resolveZoneId(timezoneId: String): ZoneId {
        return try {
            ZoneId.of(timezoneId)
        } catch (e: Exception) {
            ZoneId.systemDefault()
        }
    }

    private fun julianDay0h(year: Int, month: Int, day: Int): Double {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        val jdn = day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
        return jdn - 0.5
    }

    private fun normalizeDeg(deg: Double): Double {
        val r = deg % 360.0
        return if (r < 0.0) r + 360.0 else r
    }

    private fun mod1(value: Double): Double {
        val r = value % 1.0
        return if (r < 0.0) r + 1.0 else r
    }
}
