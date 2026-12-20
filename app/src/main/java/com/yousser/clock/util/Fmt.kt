package com.yousser.clock.util

import com.yousser.clock.alarm.AlarmMath
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** Text formatting. Arabic words, Western digits (ar-u-nu-latn). */
object Fmt {
    private val digitsLocale: Locale = Locale.forLanguageTag("ar-u-nu-latn")

    fun two(n: Int): String = n.toString().padStart(2, '0')

    // SimpleDateFormat is costly to build and not thread-safe: one cached copy per thread and pattern.
    private val formatters = ThreadLocal.withInitial { HashMap<String, SimpleDateFormat>() }

    private fun fmt(pattern: String, d: Date, zone: TimeZone): String {
        val f = formatters.get()!!.getOrPut(pattern) { SimpleDateFormat(pattern, digitsLocale) }
        f.timeZone = zone
        return f.format(d)
    }

    fun clock(d: Date, zone: TimeZone = TimeZone.getDefault()): String = fmt("HH:mm", d, zone)

    fun clockSeconds(d: Date, zone: TimeZone = TimeZone.getDefault()): String = fmt("HH:mm:ss", d, zone)

    /** "19 ديسمبر" */
    fun dayMonth(d: Date, zone: TimeZone = TimeZone.getDefault()): String = fmt("d MMMM", d, zone)

    /** Stopwatch text: mm:ss.cc */
    fun stopwatch(ms: Long): String {
        val cs = ms / 10
        val minutes = cs / 6000
        val seconds = (cs / 100) % 60
        val hundredths = cs % 100
        return "${two(minutes.toInt())}:${two(seconds.toInt())}.${two(hundredths.toInt())}"
    }

    /** Timer text: HH:MM:SS from a number of seconds. */
    fun hms(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        return "${two((s / 3600).toInt())}:${two(((s / 60) % 60).toInt())}:${two((s % 60).toInt())}"
    }

    /** City name in Arabic from the zone id, falling back to the English city part. */
    fun cityName(zoneId: String): String = cityNames.getOrPut(zoneId) {
        val fallback = zoneId.substringAfterLast('/').replace('_', ' ')
        try {
            tzNames?.getExemplarLocationName(zoneId) ?: fallback
        } catch (e: Throwable) {
            fallback
        }
    }

    private val cityNames = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val tzNames: android.icu.text.TimeZoneNames? by lazy {
        try {
            android.icu.text.TimeZoneNames.getInstance(android.icu.util.ULocale("ar"))
        } catch (e: Throwable) {
            null
        }
    }

    /** "+3 ساعات", "-5 ساعات", or "نفس التوقيت المحلي". */
    fun offsetText(zone: ZoneId, ref: Instant = Instant.now()): String {
        val diff = zone.rules.getOffset(ref).totalSeconds - ZoneId.systemDefault().rules.getOffset(ref).totalSeconds
        if (diff == 0) return "نفس التوقيت المحلي"
        val sign = if (diff > 0) "+" else "-"
        val absMinutes = abs(diff) / 60
        val h = absMinutes / 60
        val m = absMinutes % 60
        val parts = listOfNotNull(
            if (h > 0) "$h ${AlarmMath.hoursWord(h.toLong())}" else null,
            if (m > 0) "$m ${AlarmMath.minutesWord(m.toLong())}" else null
        )
        return sign + parts.joinToString(" و ")
    }

    /** "6 ساعات و 22 دقيقة", "23 ساعة و 59 دقيقة", "5 دقائق". */
    fun hoursMinutes(totalMinutes: Long): String {
        val (h, m) = AlarmMath.hoursAndMinutes(totalMinutes)
        val parts = listOfNotNull(
            if (h > 0) "$h ${AlarmMath.hoursWord(h)}" else null,
            if (m > 0 || h == 0L) "$m ${AlarmMath.minutesWord(m)}" else null
        )
        return parts.joinToString(" و ")
    }
}
