package com.damn.anotherglass.extensions.calendar

import com.damn.anotherglass.shared.calendar.AgendaEvent
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** An event as it is in the calendar. [begin] and [end] of an [isAllDay] one are in UTC. */
internal data class CalendarEvent(
    val title: String,
    val location: String?,
    val begin: Long,
    val end: Long,
    val isAllDay: Boolean,
    val color: Int
)

/** Sorts events and turns them into texts. */
internal class AgendaFormatter(
    private val now: Long,
    private val zone: TimeZone,
    private val timeFormat: DateFormat,
    private val texts: Texts
) {
    data class Texts(
        val today: String, val tomorrow: String, val allDay: String, val untitled: String,
        /** With a time */
        val until: String
    )

    private val today = localDay(now)
    private val dayFormat = SimpleDateFormat("EEEE, MMM d", Locale.getDefault())
        .apply { timeZone = TimeZone.getTimeZone("UTC") }

    init {
        timeFormat.timeZone = zone
    }

    fun format(events: List<CalendarEvent>): List<AgendaEvent> = events
        .filter { if (it.isAllDay) (it.end - 1).floorDiv(DAY) >= today else it.end > now }
        .sortedWith(compareBy({ day(it) }, { !it.isAllDay }, { it.begin }, { it.title }))
        .map { event ->
            AgendaEvent().apply {
                day = dayName(day(event))
                time = time(event)
                title = event.title.ifBlank { texts.untitled }
                location = event.location?.trim()?.ifEmpty { null }
                color = event.color
            }
        }

    /** One that has started before is still a part of today. */
    private fun day(event: CalendarEvent): Long =
        maxOf(today, if (event.isAllDay) event.begin.floorDiv(DAY) else localDay(event.begin))

    private fun localDay(time: Long): Long = (time + zone.getOffset(time)).floorDiv(DAY)

    private fun dayName(day: Long): String = when (day) {
        today -> texts.today
        today + 1 -> texts.tomorrow
        else -> dayFormat.format(Date(day * DAY))
    }

    private fun time(event: CalendarEvent): String {
        if (event.isAllDay) return texts.allDay
        // midnight still belongs to the day before
        val isSameDay = localDay(maxOf(event.begin, event.end - 1)) == day(event)
        val endTime = timeFormat.format(Date(event.end))
        val end = if (isSameDay) endTime else "${dayName(localDay(event.end))} $endTime"
        return when {
            event.begin <= now -> texts.until.format(end)
            event.end <= event.begin -> endTime
            else -> "${timeFormat.format(Date(event.begin))} \u2013 $end"
        }
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
