
package com.nemo.ai

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

object CalendarReader {

    private const val MAX_EVENTS = 15

    fun canRead(context: Context): Boolean {
        return context.checkSelfPermission(
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun answer(context: Context, question: String): String? {
        val q = question.lowercase().trim()

        val calendarRequest =
            q.contains("calendar") ||
            q.contains("my schedule") ||
            q.contains("my events") ||
            q.contains("my timetable") ||
            q.contains("next class") ||
            q.contains("upcoming class") ||
            q.contains("what do i have") ||
            q.contains("what's on") ||
            q.contains("whats on")

        if (!calendarRequest) return null

        if (!canRead(context)) {
            return "Calendar permission is not enabled yet. Please allow Nemo to read your calendar from the app permissions."
        }

        val now = Calendar.getInstance()
        val start = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val end = (start.clone() as Calendar).apply {
            when {
                q.contains("tomorrow") -> add(Calendar.DAY_OF_YEAR, 2)
                q.contains("week") || q.contains("7 days") ->
                    add(Calendar.DAY_OF_YEAR, 7)
                else -> add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        if (q.contains("tomorrow")) {
            start.add(Calendar.DAY_OF_YEAR, 1)
            end.add(Calendar.DAY_OF_YEAR, 1)
        }

        return try {
            readEvents(
                context,
                start.timeInMillis,
                end.timeInMillis,
                q.contains("tomorrow")
            )
        } catch (e: SecurityException) {
            "Nemo couldn't access the calendar. Please check calendar permission."
        } catch (e: Exception) {
            "I couldn't read the calendar right now. Please try again."
        }
    }

    private fun readEvents(
        context: Context,
        startMillis: Long,
        endMillis: Long,
        tomorrow: Boolean
    ): String {

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        android.content.ContentUris.appendId(builder, startMillis)
        android.content.ContentUris.appendId(builder, endMillis)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.ALL_DAY
        )

        val cursor: Cursor? = context.contentResolver.query(
            builder.build(),
            projection,
            null,
            null,
            CalendarContract.Instances.BEGIN + " ASC"
        )

        cursor.use { c ->
            if (c == null || !c.moveToFirst()) {
                return if (tomorrow) {
                    "You don't have any calendar events tomorrow."
                } else {
                    "I couldn't find any calendar events in that period."
                }
            }

            val titleIndex = c.getColumnIndex(
                CalendarContract.Instances.TITLE
            )
            val beginIndex = c.getColumnIndex(
                CalendarContract.Instances.BEGIN
            )
            val endIndex = c.getColumnIndex(
                CalendarContract.Instances.END
            )
            val locationIndex = c.getColumnIndex(
                CalendarContract.Instances.EVENT_LOCATION
            )
            val allDayIndex = c.getColumnIndex(
                CalendarContract.Instances.ALL_DAY
            )

            val dateFormat = DateFormat.getDateTimeInstance(
                DateFormat.MEDIUM,
                DateFormat.SHORT
            )

            val output = StringBuilder()
            output.append(
                if (tomorrow) "Your calendar for tomorrow:\n"
                else "Here is your calendar schedule:\n"
            )

            var count = 0

            do {
                if (count >= MAX_EVENTS) break

                val title = if (titleIndex >= 0)
                    c.getString(titleIndex)?.takeIf { it.isNotBlank() }
                        ?: "Untitled event"
                else "Untitled event"

                val begin = if (beginIndex >= 0)
                    c.getLong(beginIndex)
                else 0L

                val end = if (endIndex >= 0)
                    c.getLong(endIndex)
                else 0L

                val allDay = allDayIndex >= 0 &&
                    c.getInt(allDayIndex) == 1

                val location = if (locationIndex >= 0)
                    c.getString(locationIndex)?.takeIf { it.isNotBlank() }
                else null

                output.append("\n${count + 1}. $title\n")

                if (allDay) {
                    output.append("All day\n")
                } else {
                    output.append(
                        "${dateFormat.format(Date(begin))} – " +
                        "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(end))}\n"
                    )
                }

                if (location != null) {
                    output.append("Location: $location\n")
                }

                count++
            } while (c.moveToNext())

            return output.toString().trim()
        }
    }
}
