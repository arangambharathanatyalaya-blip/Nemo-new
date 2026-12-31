
package com.nemo.ai

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

object ArtistConcertReminders {

    private const val PREFS = "nemo_artist_concerts"
    private const val EVENTS = "events"
    private const val CHANNEL = "nemo_concerts"
    private const val ACTION_REMIND =
        "com.nemo.ai.ACTION_CONCERT_REMINDER"

    data class Concert(
        val id: String,
        val name: String,
        val date: String,
        val time: String,
        val place: String
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context): MutableList<Concert> {
        val result = mutableListOf<Concert>()

        try {
            val array = JSONArray(
                prefs(context).getString(EVENTS, "[]")
            )

            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)

                result.add(
                    Concert(
                        item.optString("id"),
                        item.optString("name"),
                        item.optString("date"),
                        item.optString("time"),
                        item.optString("place")
                    )
                )
            }
        } catch (_: Exception) {
        }

        return result
    }

    private fun write(
        context: Context,
        concerts: List<Concert>
    ) {
        val array = JSONArray()

        concerts.forEach { concert ->
            array.put(
                JSONObject().apply {
                    put("id", concert.id)
                    put("name", concert.name)
                    put("date", concert.date)
                    put("time", concert.time)
                    put("place", concert.place)
                }
            )
        }

        prefs(context).edit()
            .putString(EVENTS, array.toString())
            .apply()
    }

    private fun eventTime(
        date: String,
        time: String
    ): Long? {
        return try {
            val format = SimpleDateFormat(
                "yyyy-MM-dd HH:mm",
                Locale.US
            ).apply {
                isLenient = false
            }

            format.parse("$date $time")?.time
        } catch (_: Exception) {
            null
        }
    }

    fun add(
        context: Context,
        name: String,
        date: String,
        time: String,
        place: String
    ): String {

        if (name.isBlank() || place.isBlank()) {
            return "Please provide the concert name and venue."
        }

        val eventMillis = eventTime(date, time)
            ?: return "Invalid date or time. Use yyyy-MM-dd and HH:mm."

        if (eventMillis <= System.currentTimeMillis()) {
            return "This concert date and time has already passed."
        }

        val concert = Concert(
            UUID.randomUUID().toString(),
            name.trim(),
            date,
            time,
            place.trim()
        )

        val concerts = read(context)
        concerts.add(concert)
        write(context, concerts)

        schedule(context, concert, eventMillis)

        return "Concert saved!\n" +
            "Name: ${concert.name}\n" +
            "Date: ${concert.date}\n" +
            "Time: ${concert.time}\n" +
            "Place: ${concert.place}\n" +
            "Reminder: 1 day before."
    }

    private fun schedule(
        context: Context,
        concert: Concert,
        eventMillis: Long
    ) {
        val reminderMillis = eventMillis -
            24L * 60L * 60L * 1000L

        val triggerAt = maxOf(
            reminderMillis,
            System.currentTimeMillis() + 1000L
        )

        val intent = Intent(
            context,
            ArtistConcertReminderReceiver::class.java
        ).apply {
            action = ACTION_REMIND
            putExtra("id", concert.id)
            putExtra("name", concert.name)
            putExtra("date", concert.date)
            putExtra("time", concert.time)
            putExtra("place", concert.place)
        }

        val pending = PendingIntent.getBroadcast(
            context,
            concert.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val alarm = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerAt,
            pending
        )
    }

    fun list(context: Context): String {
        val concerts = read(context)
            .sortedBy { eventTime(it.date, it.time) ?: Long.MAX_VALUE }

        if (concerts.isEmpty()) {
            return "You have no saved concerts."
        }

        return buildString {
            append("Your upcoming concerts:\n\n")

            concerts.forEachIndexed { index, concert ->
                append("${index + 1}. ${concert.name}\n")
                append("Date: ${concert.date}\n")
                append("Time: ${concert.time}\n")
                append("Place: ${concert.place}\n\n")
            }
        }
    }

    fun cancel(
        context: Context,
        id: String
    ): Boolean {
        val concerts = read(context)
        val concert = concerts.find { it.id == id }
            ?: return false

        val intent = Intent(
            context,
            ArtistConcertReminderReceiver::class.java
        ).apply {
            action = ACTION_REMIND
        }

        val pending = PendingIntent.getBroadcast(
            context,
            concert.id.hashCode(),
            intent,
            PendingIntent.FLAG_NO_CREATE or
                PendingIntent.FLAG_IMMUTABLE
        )

        pending?.let {
            val alarm = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager
            alarm.cancel(it)
            it.cancel()
        }

        concerts.removeAll { it.id == id }
        write(context, concerts)

        return true
    }

    internal fun showReminder(
        context: Context,
        intent: Intent
    ) {
        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    "Concert reminders",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val name = intent.getStringExtra("name")
            ?: "Your concert"

        val date = intent.getStringExtra("date") ?: ""
        val time = intent.getStringExtra("time") ?: ""
        val place = intent.getStringExtra("place") ?: ""

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Concert tomorrow: $name")
            .setContentText("$date at $time • $place")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "$name\n$date at $time\nVenue: $place"
                    )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        manager.notify(
            intent.getStringExtra("id").hashCode(),
            notification
        )
    }
}

class ArtistConcertReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {
        if (intent.action ==
            "com.nemo.ai.ACTION_CONCERT_REMINDER"
        ) {
            ArtistConcertReminders.showReminder(
                context,
                intent
            )
        }
    }
}
