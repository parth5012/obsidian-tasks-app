package dev.parth.tasks.data

import java.time.DayOfWeek
import java.time.LocalDate

/** Completions on one day. */
data class DayCount(val day: LocalDate, val count: Int)

/** Completions in one week. [start] is the Monday the week starts on. */
data class WeekCount(val start: LocalDate, val count: Int)

/**
 * Aggregated numbers for the statistics screen.
 *
 * [last8Weeks] is oldest first, ending with the week that contains the day the
 * stats were computed for. [bestDay] is the day with the most completions, and
 * null when no completed task carries a done date.
 */
data class Stats(
    val totalDone: Int,
    val openCount: Int,
    val doneThisWeek: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val last8Weeks: List<WeekCount>,
    val bestDay: DayCount?
)

/**
 * Computes [Stats] from [tasks], using [today] as the reference day.
 *
 * Counting rules:
 * - A completed task counts on its `✅` done date.
 * - Tasks that are completed (or cancelled) but have no done date still count
 *   in [Stats.totalDone]. They cannot be placed on a day, so they are left out
 *   of the daily and weekly buckets, the streaks and [Stats.bestDay].
 * - Weeks start on Monday.
 * - [Stats.currentStreak] walks back from [today] while each day has at least
 *   one completion. When nothing was completed today it starts at yesterday,
 *   so an unfinished day does not break a streak before it ends.
 * - [Stats.bestDay] breaks ties by picking the earliest day.
 */
fun compute(tasks: List<Task>, today: LocalDate): Stats {
    val completed = tasks.filter { it.isCompleted }

    val perDay: Map<LocalDate, Int> = completed
        .mapNotNull { it.done }
        .groupingBy { it }
        .eachCount()

    val thisWeekStart = today.startOfWeek()
    val perWeek = HashMap<LocalDate, Int>()
    perDay.forEach { (day, count) ->
        val week = day.startOfWeek()
        perWeek[week] = (perWeek[week] ?: 0) + count
    }

    val last8Weeks = (7 downTo 0).map { back ->
        val start = thisWeekStart.minusWeeks(back.toLong())
        WeekCount(start, perWeek[start] ?: 0)
    }

    var cursor = if (perDay.containsKey(today)) today else today.minusDays(1)
    var currentStreak = 0
    while ((perDay[cursor] ?: 0) > 0) {
        currentStreak++
        cursor = cursor.minusDays(1)
    }

    var longestStreak = 0
    var run = 0
    var previous: LocalDate? = null
    for (day in perDay.keys.sorted()) {
        val prev = previous
        run = if (prev != null && prev.plusDays(1) == day) run + 1 else 1
        if (run > longestStreak) longestStreak = run
        previous = day
    }

    val bestDay = perDay.entries
        .sortedWith(compareByDescending<Map.Entry<LocalDate, Int>> { it.value }.thenBy { it.key })
        .firstOrNull()
        ?.let { DayCount(it.key, it.value) }

    return Stats(
        totalDone = completed.size,
        openCount = tasks.count { !it.isCompleted },
        doneThisWeek = perWeek[thisWeekStart] ?: 0,
        currentStreak = currentStreak,
        longestStreak = longestStreak,
        last8Weeks = last8Weeks,
        bestDay = bestDay
    )
}

/** Monday of the week that contains this day. */
private fun LocalDate.startOfWeek(): LocalDate =
    minusDays((dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
