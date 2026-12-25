package com.damn.anotherglass.extensions.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.text.format.DateFormat
import com.damn.anotherglass.R
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.calendar.AgendaData
import com.damn.anotherglass.shared.calendar.CalendarAPI
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.utility.hasPermission
import com.damn.xray.core.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone

/** Sends what is planned for the next days to Glass, when it asks for it. */
class CalendarExtension(private val service: GlassService, private val scope: CoroutineScope) {

    private val log = ALog(Logger.get(TAG))

    /** [open] shows it on Glass, otherwise it is there already and waits for the events. */
    fun send(open: Boolean) {
        scope.launch {
            val agenda = AgendaData()
            agenda.open = open
            agenda.enabled = service.settings.isCalendarEnabled && hasPermission(service)
            if (agenda.enabled) try {
                agenda.events = withContext(Dispatchers.IO) { load() }.toMutableList()
            } catch (e: RuntimeException) { // no calendar on this phone, or the permission is gone
                log.e(TAG, "Can't read the calendar", e)
                agenda.enabled = false
            }
            log.i(TAG, "Sending ${agenda.events.size} events, enabled: ${agenda.enabled}")
            service.send(RPCMessage(CalendarAPI.ID, agenda))
        }
    }

    private fun load() = System.currentTimeMillis().let { now ->
        AgendaFormatter(
            now, TimeZone.getDefault(), DateFormat.getTimeFormat(service),
            AgendaFormatter.Texts(
                service.getString(R.string.calendar_today),
                service.getString(R.string.calendar_tomorrow),
                service.getString(R.string.calendar_all_day),
                service.getString(R.string.calendar_untitled),
                service.getString(R.string.calendar_until)
            )
        ).format(query(now)).take(MAX_EVENTS)
    }

    private fun query(now: Long): List<CalendarEvent> {
        // all-day events are in UTC, so today's can be over already in terms of time
        val uri = Instances.CONTENT_URI.buildUpon()
            .also { ContentUris.appendId(it, now - DAY) }
            .also { ContentUris.appendId(it, now + DAYS * DAY) }
            .build()
        val columns = arrayOf(
            Instances.TITLE, Instances.EVENT_LOCATION, Instances.BEGIN, Instances.END,
            Instances.ALL_DAY, Instances.DISPLAY_COLOR, Instances.SELF_ATTENDEE_STATUS
        )
        val events = ArrayList<CalendarEvent>()
        service.contentResolver.query(
            uri, columns,
            "${Instances.VISIBLE} = 1 AND (${Instances.STATUS} IS NULL OR ${Instances.STATUS} != ${Events.STATUS_CANCELED})",
            null, "${Instances.BEGIN} ASC"
        )?.use {
            while (it.moveToNext()) {
                if (it.getInt(6) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                events += CalendarEvent(
                    it.getString(0).orEmpty(), it.getString(1), it.getLong(2), it.getLong(3),
                    it.getInt(4) != 0, it.getInt(5)
                )
            }
        }
        return events
    }

    companion object {
        private const val TAG = "CalendarExtension"
        private const val DAY = 24 * 60 * 60 * 1000L
        private const val DAYS = 7
        private const val MAX_EVENTS = 30

        fun hasPermission(context: Context) = context.hasPermission(Manifest.permission.READ_CALENDAR)
    }
}
