package com.damn.anotherglass.extensions.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class AgendaFormatterTest {

    private val chicago = TimeZone.getTimeZone("America/Chicago")
    private val now = local("2026-12-24 21:30") // already the 25th in UTC

    private fun parse(time: String, zone: TimeZone) =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = zone }.parse(time)!!.time

    private fun local(time: String) = parse(time, chicago)
    private fun utc(day: String) = parse("$day 00:00", TimeZone.getTimeZone("UTC"))

    private fun event(title: String, begin: String, end: String, location: String? = null) =
        CalendarEvent(title, location, local(begin), local(end), false, 0)

    private fun allDay(title: String, begin: String, end: String) =
        CalendarEvent(title, null, utc(begin), utc(end), true, 0)

    private fun format(vararg events: CalendarEvent) = AgendaFormatter(
        now, chicago, SimpleDateFormat("H:mm", Locale.US),
        AgendaFormatter.Texts("Today", "Tomorrow", "All day", "(No title)", "Now, until %s")
    ).format(events.toList()).map { "${it.day} | ${it.time} | ${it.title}" }

    @Test
    fun sortsByDayAndTime() = assertEquals(
        listOf(
            "Today | All day | Christmas Eve", "Today | 22:00 \u2013 23:00 | Call",
            "Tomorrow | All day | Christmas", "Tomorrow | 9:00 \u2013 10:00 | Breakfast"
        ),
        format(
            event("Breakfast", "2026-12-25 09:00", "2026-12-25 10:00"),
            allDay("Christmas", "2026-12-25", "2026-12-26"),
            event("Call", "2026-12-24 22:00", "2026-12-24 23:00"),
            allDay("Christmas Eve", "2026-12-24", "2026-12-25")
        )
    )

    @Test
    fun leavesOutWhatIsOver() = assertEquals(
        emptyList<String>(),
        format(
            event("Lunch", "2026-12-24 12:00", "2026-12-24 13:00"),
            allDay("Yesterday", "2026-12-23", "2026-12-24")
        )
    )

    @Test
    fun showsWhatHasStartedBefore() = assertEquals(
        listOf("Today | All day | Holiday", "Today | Now, until 22:00 | Dinner"),
        format(
            event("Dinner", "2026-12-24 19:00", "2026-12-24 22:00"),
            allDay("Holiday", "2026-12-20", "2027-01-02")
        )
    )

    @Test
    fun namesTheDayOnlyIfItEndsOnAnother() = assertEquals(
        listOf("Today | 22:00 \u2013 0:00 | Until midnight", "Today | 23:00 \u2013 Tomorrow 6:00 | Night train"),
        format(
            event("Until midnight", "2026-12-24 22:00", "2026-12-25 00:00"),
            event("Night train", "2026-12-24 23:00", "2026-12-25 06:00")
        )
    )

    @Test
    fun handlesMissingDetails() {
        assertEquals(
            listOf("Tomorrow | 8:00 | (No title)"),
            format(event(" ", "2026-12-25 08:00", "2026-12-25 08:00"))
        )
    }
}
