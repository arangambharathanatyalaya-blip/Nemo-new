
package com.nemo.ai

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ArtistConcertCalendar {

    private const val PREF = "nemo_artist_calendar"
    private const val PENDING = "pending_event"

    data class Event(
        val title: String,
        val date: String,
        val time: String,
        val place: String
    )

    fun handle(context: Context, raw: String): String? {
        val input = raw.trim()
        val prefs = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

        val pending = prefs.getString(PENDING, null)

        if (pending != null) {
            if (
                input.equals("cancel", true) ||
                input.equals("no", true) ||
                input.equals("cancel concert", true)
            ) {
                prefs.edit().remove(PENDING).apply()
                return "Concert creation cancelled."
            }

            if (input.matches(Regex(
                    "(?i)^(yes|yeah|y|confirm|save|save it|yes save it|confirm it)[.! ]*$"
                ))
            ) {
                val event = try {
                    JSONObject(pending)
                } catch (_: Exception) {
                    prefs.edit().remove(PENDING).apply()
                    return "The pending concert details were invalid. Please enter them again."
                }

                val result = save(
                    context,
                    Event(
                        event.optString("title"),
                        event.optString("date"),
                        event.optString("time"),
                        event.optString("place")
                    )
                )

                if (!result.startsWith("ERROR:")) {
                    prefs.edit().remove(PENDING).apply()
                }

                return result.removePrefix("ERROR:")
            }

            if (
                input.contains(" concert ", true) ||
                input.contains(" performance ", true)
            ) {
                prefs.edit().remove(PENDING).apply()
            } else {
                return null
            }
        }

        if (input.matches(Regex(
                "(?i)^(list|show|view)( my)? (upcoming )?(concerts|performances|events)[.! ]*$"
            ))
        ) {
            return list(context)
        }

        val cancelMatch = Regex(
            "(?i)^(cancel|delete|remove) (my )?(concert|performance|event)\\s+(.+)$"
        ).find(input)

        if (cancelMatch != null) {
            return cancelByName(
                context,
                cancelMatch.groupValues[4].trim()
            )
        }

        val datePattern =
            """(?:\d{4}-\d{1,2}-\d{1,2}|\d{1,2}\s+(?:January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\s+\d{4})"""

        val timePattern =
            """(?:\d{1,2}:\d{2}\s*(?:AM|PM)|\d{1,2}\s*(?:AM|PM)|(?:[01]?\d|2[0-3]):[0-5]\d)"""

        val pattern = Regex(
            "(?is)^(.+?)\\s+on\\s+($datePattern)\\s+at\\s+($timePattern)\\s+in\\s+(.+?)\\s*[.!]*$"
        )

        val match = pattern.find(input) ?: return null

        var title = match.groupValues[1].trim()

        title = title.replace(
            Regex("(?i)^(please\\s+)?(add|create|schedule|save)\\s+"),
            ""
        )

        title = title.replace(
            Regex("(?i)^(a\\s+)?(concert|performance|event)\\s+(called\\s+)?"),
            ""
        ).trim()

        val event = Event(
            title = title,
            date = match.groupValues[2].trim(),
            time = match.groupValues[3].trim(),
            place = match.groupValues[4].trim()
        )

        if (event.title.isBlank() || event.place.isBlank()) {
            return "Please provide the event name and venue."
        }

        val start = parseDateTime(event.date, event.time)
            ?: return "I couldn't understand that date or time. Try: Mirudangam concert on 15 January 2027 at 6:30 PM in Chennai."

        if (start.time <= System.currentTimeMillis()) {
            return "That event date and time has already passed. Please give me a future date."
        }

        prefs.edit().putString(
            PENDING,
            JSONObject()
                .put("title", event.title)
                .put("date", event.date)
                .put("time", event.time)
                .put("place", event.place)
                .toString()
        ).apply()

        return """
            # 🎶 Confirm your concert

            **Event:** ${event.title}
            **Date:** ${event.date}
            **Time:** ${event.time}
            **Venue:** ${event.place}

            **Reminder:** 1 day before.

            Say **Yes** to save this event to Google Calendar, or **Cancel** to discard it.
        """.trimIndent()
    }

    private fun hasCalendarPermission(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED
    }

    private fun save(context: Context, event: Event): String {
        if (!hasCalendarPermission(context)) {
            openPermissionSettings(context)
            return "ERROR: Nemo needs Calendar permission. Please allow Calendar access in Nemo's app permissions, then confirm the concert again."
        }

        val start = parseDateTime(event.date, event.time)
            ?: return "ERROR: I couldn't understand the event date or time."

        val calendars = context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
            ),
            "${CalendarContract.Calendars.VISIBLE}=1 AND " +
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL}>=?",
            arrayOf(
                CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()
            ),
            null
        ) ?: return "ERROR: I couldn't find an available calendar."

        var calendarId: Long? = null

        calendars.use {
            while (it.moveToNext()) {
                val type = it.getString(1)

                if (type == "com.google") {
                    calendarId = it.getLong(0)
                    break
                }
            }
        }

        if (calendarId == null) {
            return "ERROR: I couldn't find a writable Google Calendar. Please add or enable your Google account in the tablet's Calendar app."
        }

        val end = start.time + 60L * 60L * 1000L

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, event.title)
            put(CalendarContract.Events.DESCRIPTION, "Created by Nemo")
            put(CalendarContract.Events.EVENT_LOCATION, event.place)
            put(CalendarContract.Events.DTSTART, start.time)
            put(CalendarContract.Events.DTEND, end)
            put(
                CalendarContract.Events.EVENT_TIMEZONE,
                TimeZone.getDefault().id
            )
            put(CalendarContract.Events.HAS_ALARM, 1)
        }

        val uri = try {
            context.contentResolver.insert(
                CalendarContract.Events.CONTENT_URI,
                values
            )
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }

        if (uri == null) {
            return "ERROR: Google Calendar couldn't save this event. Please check Calendar permissions and try again."
        }

        val eventId = uri.lastPathSegment?.toLongOrNull()

        if (eventId != null) {
            try {
                val reminder = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, 1440)
                    put(
                        CalendarContract.Reminders.METHOD,
                        CalendarContract.Reminders.METHOD_ALERT
                    )
                }

                context.contentResolver.insert(
                    CalendarContract.Reminders.CONTENT_URI,
                    reminder
                )
            } catch (_: Exception) {
                // Event remains saved if reminder insertion fails.
            }
        }

        return """
            # ✅ Concert saved to Google Calendar!

            **${event.title}**
            📅 ${event.date}
            🕒 ${event.time}
            📍 ${event.place}

            🔔 Nemo requested a reminder 1 day before.
            ⏱️ Event duration: 1 hour (default).
        """.trimIndent()
    }

    fun list(context: Context): String {
        if (!hasCalendarPermission(context)) {
            openPermissionSettings(context)
            return "Please allow Calendar permission in Nemo's app settings, then ask me to list your concerts again."
        }

        val now = System.currentTimeMillis()

        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.EVENT_LOCATION
        )

        val cursor = try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                "${CalendarContract.Events.DTSTART}>=? AND " +
                    "${CalendarContract.Events.DELETED}=0",
                arrayOf(now.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )
        } catch (_: Exception) {
            null
        } ?: return "I couldn't read Google Calendar."

        val items = mutableListOf<String>()

        cursor.use {
            while (it.moveToNext() && items.size < 30) {
                val title = it.getString(1) ?: ""
                val place = it.getString(3) ?: ""
                val time = it.getLong(2)

                items.add(
                    "• **$title**\n" +
                        "  ${Date(time)}" +
                        if (place.isNotBlank()) "\n  📍 $place" else ""
                )
            }
        }

        return if (items.isEmpty()) {
            "You don't have any upcoming calendar events."
        } else {
            "# 📅 Upcoming calendar events\n\n" +
                items.joinToString("\n\n")
        }
    }

    private fun cancelByName(context: Context, name: String): String {
        if (!hasCalendarPermission(context)) {
            openPermissionSettings(context)
            return "Please allow Calendar permission before cancelling an event."
        }

        val cursor = try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events._ID,
                    CalendarContract.Events.TITLE
                ),
                "${CalendarContract.Events.TITLE} LIKE ? AND " +
                    "${CalendarContract.Events.DTSTART}>=?",
                arrayOf(
                    "%$name%",
                    System.currentTimeMillis().toString()
                ),
                null
            )
        } catch (_: Exception) {
            null
        } ?: return "I couldn't search Google Calendar."

        val ids = mutableListOf<Long>()

        cursor.use {
            while (it.moveToNext()) {
                ids.add(it.getLong(0))
            }
        }

        if (ids.isEmpty()) {
            return "I couldn't find an upcoming event matching \"$name\"."
        }

        if (ids.size > 1) {
            return "I found more than one matching event. Please include more of its name so I can identify the correct one."
        }

        return try {
            val deleted = context.contentResolver.delete(
                CalendarContract.Events.CONTENT_URI,
                "${CalendarContract.Events._ID}=?",
                arrayOf(ids.first().toString())
            )

            if (deleted > 0) {
                "✅ Event cancelled in Google Calendar."
            } else {
                "I couldn't cancel that event."
            }
        } catch (_: Exception) {
            "I couldn't cancel that event. Please check Calendar permissions."
        }
    }

    private fun parseDateTime(date: String, time: String): Date? {
        val dateFormats = listOf(
            "yyyy-MM-dd",
            "d MMMM yyyy",
            "d MMM yyyy"
        )

        val timeFormats = listOf(
            "h:mm a",
            "h a",
            "HH:mm"
        )

        val parsedDate = dateFormats.firstNotNullOfOrNull { format ->
            try {
                SimpleDateFormat(format, Locale.ENGLISH).apply {
                    isLenient = false
                }.parse(date)
            } catch (_: Exception) {
                null
            }
        } ?: return null

        val parsedTime = timeFormats.firstNotNullOfOrNull { format ->
            try {
                SimpleDateFormat(format, Locale.ENGLISH).apply {
                    isLenient = false
                }.parse(time.uppercase(Locale.ENGLISH))
            } catch (_: Exception) {
                null
            }
        } ?: return null

        val dateCal = Calendar.getInstance().apply {
            this.time = parsedDate
        }

        val timeCal = Calendar.getInstance().apply {
            this.time = parsedTime
        }

        return Calendar.getInstance().apply {
            set(
                dateCal.get(Calendar.YEAR),
                dateCal.get(Calendar.MONTH),
                dateCal.get(Calendar.DAY_OF_MONTH),
                timeCal.get(Calendar.HOUR_OF_DAY),
                timeCal.get(Calendar.MINUTE),
                0
            )
            set(Calendar.MILLISECOND, 0)
        }.time
    }

    private fun openPermissionSettings(context: Context) {
        try {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
}
