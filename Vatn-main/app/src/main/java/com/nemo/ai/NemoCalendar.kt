
package com.nemo.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class NemoCalendarEvent(
    val id: Long,
    val title: String,
    val startTime: Long,
    val endTime: Long,
    val allDay: Boolean,
    val location: String,
    val description: String,
    val meetingLink: String
)

object NemoCalendar {

    fun hasPermission(context: Context): Boolean {
        return context.checkSelfPermission(
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun getEvents(
        context: Context,
        startDayOffset: Int = 0,
        numberOfDays: Int = 1
    ): List<NemoCalendarEvent> {

        if (!hasPermission(context)) return emptyList()

        val startCalendar = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, startDayOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val endCalendar = startCalendar.clone() as Calendar
        endCalendar.add(
            Calendar.DAY_OF_YEAR,
            numberOfDays.coerceIn(1, 30)
        )

        val uri = CalendarContract.Instances.CONTENT_URI
            .buildUpon()
            .appendPath(startCalendar.timeInMillis.toString())
            .appendPath(endCalendar.timeInMillis.toString())
            .build()

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION
        )

        val events = mutableListOf<NemoCalendarEvent>()

        try {
            val cursor: Cursor? = context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )

            cursor?.use {

                while (it.moveToNext()) {

                    fun value(column: String): Int {
                        return it.getColumnIndex(column)
                    }

                    val idCol = value(CalendarContract.Instances.EVENT_ID)
                    val titleCol = value(CalendarContract.Instances.TITLE)
                    val beginCol = value(CalendarContract.Instances.BEGIN)
                    val endCol = value(CalendarContract.Instances.END)
                    val allDayCol = value(CalendarContract.Instances.ALL_DAY)
                    val locationCol = value(CalendarContract.Instances.EVENT_LOCATION)
                    val descriptionCol = value(CalendarContract.Instances.DESCRIPTION)

                    val location = if (locationCol >= 0) {
                        it.getString(locationCol) ?: ""
                    } else ""

                    val description = if (descriptionCol >= 0) {
                        it.getString(descriptionCol) ?: ""
                    } else ""

                    val combined = "$location\n$description"

                    events.add(
                        NemoCalendarEvent(
                            id = if (idCol >= 0) it.getLong(idCol) else 0L,
                            title = if (titleCol >= 0) {
                                it.getString(titleCol) ?: "Untitled event"
                            } else "Untitled event",
                            startTime = if (beginCol >= 0) it.getLong(beginCol) else 0L,
                            endTime = if (endCol >= 0) it.getLong(endCol) else 0L,
                            allDay = allDayCol >= 0 && it.getInt(allDayCol) == 1,
                            location = location,
                            description = description,
                            meetingLink = findMeetingLink(combined)
                        )
                    )
                }
            }

        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: Exception) {
            return emptyList()
        }

        return events
    }

    fun formatEvents(events: List<NemoCalendarEvent>): String {

        if (events.isEmpty()) {
            return "I couldn't find any events for that date in your synced calendar. " +
                "Please check that Google Calendar is synced with this tablet."
        }

        val formatter = SimpleDateFormat(
            "hh:mm a",
            Locale.getDefault()
        )

        return buildString {
            events.forEachIndexed { index, event ->

                if (index > 0) append("\n\n")

                append("📅 ")
                append(event.title)
                append("\n")

                if (event.allDay) {
                    append("All day")
                } else {
                    append(formatter.format(Date(event.startTime)))
                    append(" – ")
                    append(formatter.format(Date(event.endTime)))
                }

                if (event.location.isNotBlank()) {
                    append("\nLocation: ")
                    append(event.location)
                }

                if (event.meetingLink.isNotBlank()) {
                    append("\nMeeting link: ")
                    append(event.meetingLink)
                }
            }
        }
    }

    private fun findMeetingLink(text: String): String {

        val regex = Regex("""https?://[^\s<>"']+""")

        for (match in regex.findAll(text)) {

            val link = match.value.trimEnd('.', ',', ';', ')', ']', '}')

            val host = runCatching {
                Uri.parse(link).host?.lowercase(Locale.ROOT)
            }.getOrNull() ?: continue

            val isMeet = host == "meet.google.com"

            val isZoom = host == "zoom.us" ||
                host.endsWith(".zoom.us") ||
                host == "zoom.com" ||
                host.endsWith(".zoom.com")

            if (isMeet || isZoom) return link
        }

        return ""
    }
}
