
package com.nemo.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import java.util.Calendar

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

    fun getUpcomingEvents(
        context: Context,
        daysAhead: Int = 7
    ): List<NemoCalendarEvent> {

        if (!hasPermission(context)) return emptyList()

        val start = System.currentTimeMillis()

        val end = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, daysAhead.coerceIn(1, 30))
        }.timeInMillis

        val uri = CalendarContract.Instances.CONTENT_URI
            .buildUpon()
            .appendPath(start.toString())
            .appendPath(end.toString())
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

                val idCol = it.getColumnIndex(
                    CalendarContract.Instances.EVENT_ID
                )

                val titleCol = it.getColumnIndex(
                    CalendarContract.Instances.TITLE
                )

                val beginCol = it.getColumnIndex(
                    CalendarContract.Instances.BEGIN
                )

                val endCol = it.getColumnIndex(
                    CalendarContract.Instances.END
                )

                val allDayCol = it.getColumnIndex(
                    CalendarContract.Instances.ALL_DAY
                )

                val locationCol = it.getColumnIndex(
                    CalendarContract.Instances.EVENT_LOCATION
                )

                val descriptionCol = it.getColumnIndex(
                    CalendarContract.Instances.DESCRIPTION
                )

                while (it.moveToNext()) {

                    val title = if (titleCol >= 0) {
                        it.getString(titleCol) ?: "Untitled event"
                    } else {
                        "Untitled event"
                    }

                    val location = if (locationCol >= 0) {
                        it.getString(locationCol) ?: ""
                    } else {
                        ""
                    }

                    val description = if (descriptionCol >= 0) {
                        it.getString(descriptionCol) ?: ""
                    } else {
                        ""
                    }

                    val combinedText = "$location\n$description"
                    val link = findMeetingLink(combinedText)

                    events.add(
                        NemoCalendarEvent(
                            id = if (idCol >= 0) {
                                it.getLong(idCol)
                            } else {
                                0L
                            },
                            title = title,
                            startTime = if (beginCol >= 0) {
                                it.getLong(beginCol)
                            } else {
                                0L
                            },
                            endTime = if (endCol >= 0) {
                                it.getLong(endCol)
                            } else {
                                0L
                            },
                            allDay = allDayCol >= 0 &&
                                it.getInt(allDayCol) == 1,
                            location = location,
                            description = description,
                            meetingLink = link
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

    private fun findMeetingLink(text: String): String {

        val regex = Regex("""https?://[^\s<>"']+""")

        for (match in regex.findAll(text)) {

            val link = match.value.trimEnd(
                '.', ',', ';', ')', ']', '}'
            )

            val host = runCatching {
                Uri.parse(link).host?.lowercase()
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
