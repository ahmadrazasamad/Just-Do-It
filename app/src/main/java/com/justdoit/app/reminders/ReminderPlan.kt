package com.justdoit.app.reminders

import com.justdoit.app.data.ReminderSlot
import com.justdoit.app.ui.common.countOf
import com.justdoit.app.ui.common.number
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Pure decisions behind the reminders (no Android), so they can be unit-tested. */
object ReminderPlan {

    /**
     * How many task alarms are kept set at once. Android allows an app about 500 alarms; the
     * soonest ones are set, and each alarm that fires tops the set up again.
     */
    const val MAX_ALARMS = 100

    /** The alarms to set: future reminders only, soonest first, at most [max]. */
    fun alarmsToSet(slots: List<ReminderSlot>, nowMillis: Long, max: Int = MAX_ALARMS): List<ReminderSlot> =
        slots.filter { it.triggerAtMillis > nowMillis }.sortedBy { it.triggerAtMillis }.take(max)

    /**
     * Whether an alarm that just fired still belongs to the task: the task is still active and
     * still reminds at that moment (it wasn't moved to another time meanwhile). A minute of
     * slack covers alarms the system delivers a little late.
     */
    fun stillDue(currentTriggerMillis: Long?, firedTriggerMillis: Long, nowMillis: Long): Boolean =
        currentTriggerMillis != null &&
            currentTriggerMillis == firedTriggerMillis &&
            nowMillis >= firedTriggerMillis - 60_000

    /**
     * The next time the daily summary runs: today at [time] if that's still ahead and today's
     * summary hasn't been shown yet ([shownOn]), else tomorrow. So it shows at most once a day,
     * even after its time is changed to later the same day or the phone moves to a time zone
     * further west.
     */
    fun nextSummary(nowMillis: Long, time: LocalTime, zone: ZoneId, shownOn: LocalDate? = null): Long {
        val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
        val today = now.toLocalDate()
        var next = today.atTime(time).atZone(zone)
        if (!next.isAfter(now) || shownOn == today) next = today.plusDays(1).atTime(time).atZone(zone)
        return next.toInstant().toEpochMilli()
    }

    /**
     * After the phone starts again: whether today's summary time has passed without it being
     * shown (the phone was off then), so it's shown once now.
     */
    fun summaryMissedToday(nowMillis: Long, time: LocalTime, zone: ZoneId, shownOn: LocalDate?): Boolean {
        val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
        return shownOn != now.toLocalDate() && !now.toLocalDate().atTime(time).atZone(zone).isAfter(now)
    }

    /**
     * When an alarm fires, the other reminders due at the same moment (within the last
     * [SAME_MINUTE_MS]) are posted along with it, before one sync, so none of them arrives late.
     */
    const val SAME_MINUTE_MS = 60_000L

    /**
     * The summary notification's title. Overdue tasks count among today's:
     * "5 tasks today · 2 overdue", or "3 overdue tasks" / "4 tasks today" when there's one kind.
     */
    fun summaryTitle(overdue: Int, dueToday: Int): String {
        return when {
            dueToday == 0 -> countOf(overdue, "overdue task")
            overdue == 0 -> "${countOf(dueToday, "task")} today"
            else -> "${countOf(overdue + dueToday, "task")} today · ${number(overdue)} overdue"
        }
    }

    /** The summary's one-line text: the first few titles, then "…" if there are more. */
    fun summaryText(titles: List<String>, maxTitles: Int = 3): String {
        val shown = titles.take(maxTitles).joinToString(", ")
        return if (titles.size > maxTitles) "$shown, …" else shown
    }
}
