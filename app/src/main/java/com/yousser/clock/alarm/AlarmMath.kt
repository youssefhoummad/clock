package com.yousser.clock.alarm

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/** Pure date arithmetic for alarms, kept free of Android types so it can be unit tested. */
object AlarmMath {
    const val ALL_DAYS = 0x7F
    const val WEEKDAYS = 0x1F

    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    /**
     * The next moment strictly after [now] when an alarm at [hour]:[minute] rings.
     * [daysMask] 0 means a one-time alarm (today if still ahead, otherwise tomorrow).
     */
    fun nextTrigger(hour: Int, minute: Int, daysMask: Int, now: ZonedDateTime): ZonedDateTime {
        val time = LocalTime.of(hour, minute)
        val today = now.toLocalDate()
        for (offset in 0..8) {
            val date = today.plusDays(offset.toLong())
            if (daysMask != 0 && (daysMask and dayBit(date.dayOfWeek)) == 0) continue
            // ZonedDateTime.of moves a time lost in a DST gap forward, and picks the earlier offset in an overlap.
            val candidate = ZonedDateTime.of(LocalDateTime.of(date, time), now.zone)
            if (candidate.isAfter(now)) return candidate
        }
        return ZonedDateTime.of(LocalDateTime.of(today.plusDays(1), time), now.zone)
    }

    /**
     * The next ring the member will actually hear: like [nextTrigger], but an occurrence the member
     * skipped ([skippedTriggerMs], 0 for none) is passed over for the one after it.
     */
    fun nextRing(hour: Int, minute: Int, daysMask: Int, skippedTriggerMs: Long, now: ZonedDateTime): ZonedDateTime {
        val trigger = nextTrigger(hour, minute, daysMask, now)
        return if (isSkipped(skippedTriggerMs, trigger.toInstant().toEpochMilli())) {
            nextTrigger(hour, minute, daysMask, trigger.plusMinutes(1))
        } else {
            trigger
        }
    }

    /** Whole minutes from [now] until [target], never negative. */
    fun wholeMinutesUntil(now: ZonedDateTime, target: ZonedDateTime): Long {
        val d = Duration.between(now.toInstant(), target.toInstant())
        return if (d.isNegative) 0L else d.toMinutes()
    }

    /** Human text such as "6 ساعات و 22 دقيقة" (numbers are returned separately for styling). */
    fun hoursAndMinutes(totalMinutes: Long): Pair<Long, Long> = Pair(totalMinutes / 60, totalMinutes % 60)

    fun hoursWord(h: Long): String = when (h) {
        1L -> "ساعة"
        2L -> "ساعتان"
        in 3L..10L -> "ساعات"
        else -> "ساعة"
    }

    fun minutesWord(m: Long): String = when (m) {
        2L -> "دقيقتان"
        in 3L..10L -> "دقائق"
        else -> "دقيقة"
    }

    /** How long before a ring the pre-ring notification appears. */
    const val PRE_RING_MINUTES = 10L

    /**
     * When the pre-ring notification should be posted for a ring at [triggerMs], or null when that
     * moment is already past (the notification would be late, so it is not shown).
     */
    fun preRingAt(triggerMs: Long, nowMs: Long, leadMinutes: Long = PRE_RING_MINUTES): Long? {
        val at = triggerMs - leadMinutes * 60_000L
        return if (at > nowMs) at else null
    }

    /** The member may snooze while the snoozes used in this ring are below the limit. */
    fun snoozeAllowed(used: Int, limit: Int): Boolean = used < limit

    /** True when the member skipped exactly this occurrence (0 means nothing skipped). */
    fun isSkipped(skippedTriggerMs: Long, triggerMs: Long): Boolean =
        skippedTriggerMs != 0L && skippedTriggerMs == triggerMs

    /**
     * Volume fraction for step [step] of [steps] in the rising-volume ramp. It starts at 10% of
     * [target] and reaches [target] on the last step.
     */
    fun risingVolume(step: Int, steps: Int, target: Float): Float {
        if (steps <= 0) return target.coerceIn(0f, 1f)
        val t = (step.coerceIn(0, steps)).toFloat() / steps
        return (target * (0.1f + 0.9f * t)).coerceIn(0f, 1f)
    }

    fun repeatLabel(daysMask: Int): String = when (daysMask) {
        0 -> "مرة"
        ALL_DAYS -> "يومياً"
        WEEKDAYS -> "أيام العمل"
        else -> listOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY
        ).filter { (daysMask and dayBit(it)) != 0 }.joinToString(" ") { dayNameAr(it) }
    }

    fun dayNameAr(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "الاثنين"
        DayOfWeek.TUESDAY -> "الثلاثاء"
        DayOfWeek.WEDNESDAY -> "الأربعاء"
        DayOfWeek.THURSDAY -> "الخميس"
        DayOfWeek.FRIDAY -> "الجمعة"
        DayOfWeek.SATURDAY -> "السبت"
        DayOfWeek.SUNDAY -> "الأحد"
    }
}
