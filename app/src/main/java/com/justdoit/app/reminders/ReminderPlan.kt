package com.justdoit.app.reminders

import com.justdoit.app.data.ReminderSlot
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

    /** The next time the daily summary runs: today at [time] if that's still ahead, else tomorrow. */
    fun nextSummary(nowMillis: Long, time: LocalTime, zone: ZoneId): Long {
        val now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zone)
        var next = now.toLocalDate().atTime(time).atZone(zone)
        if (!next.isAfter(now)) next = now.toLocalDate().plusDays(1).atTime(time).atZone(zone)
        return next.toInstant().toEpochMilli()
    }

    /**
     * The summary notification's title. Overdue tasks count among today's:
     * "5 tasks today · 2 overdue", or "3 overdue tasks" / "4 tasks today" when there's one kind.
     */
    fun summaryTitle(overdue: Int, dueToday: Int): String {
        fun tasks(n: Int) = if (n == 1) "1 task" else "$n tasks"
        return when {
            dueToday == 0 -> if (overdue == 1) "1 overdue task" else "$overdue overdue tasks"
            overdue == 0 -> "${tasks(dueToday)} today"
            else -> "${tasks(overdue + dueToday)} today · $overdue overdue"
        }
    }

    /** The summary's one-line text: the first few titles, then "…" if there are more. */
    fun summaryText(titles: List<String>, maxTitles: Int = 3): String {
        val shown = titles.take(maxTitles).joinToString(", ")
        return if (titles.size > maxTitles) "$shown, …" else shown
    }
}
