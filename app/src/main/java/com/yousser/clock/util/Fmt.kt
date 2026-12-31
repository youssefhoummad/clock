package com.yousser.clock.util

import android.content.res.Resources
import com.yousser.clock.R
import com.yousser.clock.alarm.AlarmMath
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * Text formatting. Every word comes from the resources (see res/values/strings.xml); the numbers
 * are Western digits (ar-u-nu-latn).
 */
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

    /**
     * The Arabic phrase for a number of hours: "ساعة واحدة", "ساعتين", "3 ساعات", "11 ساعة".
     * The numeral belongs to the phrase, and Arabic leaves it out for one and two.
     */
    fun hoursPhrase(res: Resources, h: Long): String = when {
        h == 1L -> res.getString(R.string.hours_one)
        h == 2L -> res.getString(R.string.hours_two)
        h in 3L..10L -> "$h ${res.getString(R.string.hours_few)}"
        else -> "$h ${res.getString(R.string.hours_many)}"
    }

    /** The Arabic phrase for a number of minutes, with the same forms as [hoursPhrase]. */
    fun minutesPhrase(res: Resources, m: Long): String = when {
        m == 1L -> res.getString(R.string.minutes_one)
        m == 2L -> res.getString(R.string.minutes_two)
        m in 3L..10L -> "$m ${res.getString(R.string.minutes_few)}"
        else -> "$m ${res.getString(R.string.minutes_many)}"
    }

    /** "+3 ساعات", "-5 ساعات", or "نفس التوقيت المحلي". */
    fun offsetText(res: Resources, zone: ZoneId, ref: Instant = Instant.now()): String {
        val diff = zone.rules.getOffset(ref).totalSeconds - ZoneId.systemDefault().rules.getOffset(ref).totalSeconds
        if (diff == 0) return res.getString(R.string.same_local_time)
        val sign = if (diff > 0) "+" else "-"
        val absMinutes = abs(diff) / 60
        val h = absMinutes / 60
        val m = absMinutes % 60
        val parts = listOfNotNull(
            if (h > 0) hoursPhrase(res, h.toLong()) else null,
            if (m > 0) minutesPhrase(res, m.toLong()) else null
        )
        // A difference under a minute has no hours or minutes to print.
        if (parts.isEmpty()) return res.getString(R.string.same_local_time)
        return sign + parts.joinToString(res.getString(R.string.duration_join))
    }

    /** "6 ساعات و 22 دقيقة", "23 ساعة و 59 دقيقة", "5 دقائق". */
    fun hoursMinutes(res: Resources, totalMinutes: Long): String {
        val (h, m) = AlarmMath.hoursAndMinutes(totalMinutes)
        val parts = listOfNotNull(
            if (h > 0) hoursPhrase(res, h) else null,
            if (m > 0 || h == 0L) minutesPhrase(res, m) else null
        )
        return parts.joinToString(res.getString(R.string.duration_join))
    }

    /** "مرة", "يومياً", "أيام العمل", or the chosen days: "الاثنين الأربعاء". */
    fun repeatLabel(res: Resources, daysMask: Int): String = when (daysMask) {
        0 -> res.getString(R.string.repeat_once)
        AlarmMath.ALL_DAYS -> res.getString(R.string.repeat_daily)
        AlarmMath.WEEKDAYS -> res.getString(R.string.repeat_weekdays)
        else -> listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
        ).filter { (daysMask and AlarmMath.dayBit(it)) != 0 }.joinToString(" ") { dayName(res, it) }
    }

    fun dayName(res: Resources, day: DayOfWeek): String = res.getString(
        when (day) {
            DayOfWeek.MONDAY -> R.string.day_monday
            DayOfWeek.TUESDAY -> R.string.day_tuesday
            DayOfWeek.WEDNESDAY -> R.string.day_wednesday
            DayOfWeek.THURSDAY -> R.string.day_thursday
            DayOfWeek.FRIDAY -> R.string.day_friday
            DayOfWeek.SATURDAY -> R.string.day_saturday
            DayOfWeek.SUNDAY -> R.string.day_sunday
        }
    )
}
