
package com.nemo.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.util.Calendar
import org.json.JSONObject

object ClassMeetingReminders {

    private const val PREFS = "nemo_class_meetings"
    private const val CHANNEL = "nemo_meeting_reminders"
    private const val ACTION_FIRE = "com.nemo.ai.CLASS_MEETING_FIRE"

    private const val EXTRA_ID = "meeting_id"
    private const val EXTRA_TITLE = "meeting_title"
    private const val EXTRA_PLATFORM = "meeting_platform"
    private const val EXTRA_LINK = "meeting_link"
    private const val EXTRA_DAY = "meeting_day"
    private const val EXTRA_HOUR = "meeting_hour"
    private const val EXTRA_MINUTE = "meeting_minute"

    fun scheduleWeekly(
        context: Context,
        id: Int,
        className: String,
        dayOfWeek: Int,
        hour: Int,
        minute: Int,
        platform: String,
        meetingLink: String = ""
    ): Boolean {

        if (id <= 0 ||
            className.isBlank() ||
            dayOfWeek !in Calendar.SUNDAY..Calendar.SATURDAY ||
            hour !in 0..23 ||
            minute !in 0..59
        ) return false

        val service = platform.trim().lowercase()

        if (service != "google meet" &&
            service != "meet" &&
            service != "zoom"
        ) return false

        val cleanPlatform =
            if (service == "zoom") "Zoom" else "Google Meet"

        val link = meetingLink.trim()

        if (link.isNotEmpty()) {
            val uri = runCatching { Uri.parse(link) }.getOrNull()
                ?: return false

            if (uri.scheme != "https" && uri.scheme != "http") {
                return false
            }
        }

        val data = JSONObject().apply {
            put("id", id)
            put("title", className.trim())
            put("day", dayOfWeek)
            put("hour", hour)
            put("minute", minute)
            put("platform", cleanPlatform)
            put("link", link)
        }

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("class_$id", data.toString())
            .apply()

        return scheduleNext(context, data)
    }

    fun cancel(context: Context, id: Int) {

        val prefs =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent =
            Intent(context, ClassMeetingReminderReceiver::class.java)
                .setAction(ACTION_FIRE)
                .setData(Uri.parse("nemo-class://$id"))

        val pending = PendingIntent.getBroadcast(
            context,
            id,
            intent,
            PendingIntent.FLAG_NO_CREATE or
                PendingIntent.FLAG_IMMUTABLE
        )

        if (pending != null) {
            alarmManager.cancel(pending)
            pending.cancel()
        }

        prefs.edit().remove("class_$id").apply()
    }

    private fun scheduleNext(
        context: Context,
        data: JSONObject
    ): Boolean {

        val id = data.optInt("id")
        val day = data.optInt("day")
        val hour = data.optInt("hour")
        val minute = data.optInt("minute")

        val next = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.WEEK_OF_YEAR, 1)
            }
        }

        val intent =
            Intent(context, ClassMeetingReminderReceiver::class.java).apply {
                action = ACTION_FIRE
                this.data = Uri.parse("nemo-class://$id")
                putExtra(EXTRA_ID, id)
                putExtra(EXTRA_TITLE, data.optString("title"))
                putExtra(EXTRA_PLATFORM, data.optString("platform"))
                putExtra(EXTRA_LINK, data.optString("link"))
                putExtra(EXTRA_DAY, day)
                putExtra(EXTRA_HOUR, hour)
                putExtra(EXTRA_MINUTE, minute)
            }

        val pending = PendingIntent.getBroadcast(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        return try {

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {

                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    next.timeInMillis,
                    pending
                )

            } else {

                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    next.timeInMillis,
                    pending
                )
            }

            true

        } catch (_: SecurityException) {
            false
        }
    }

    internal fun showReminder(
        context: Context,
        id: Int,
        title: String,
        platform: String,
        link: String
    ) {

        createChannel(context)

        val destination = if (link.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(link))
        } else {
            val home = if (platform.equals("Zoom", true)) {
                "https://zoom.us"
            } else {
                "https://meet.google.com"
            }

            Intent(Intent.ACTION_VIEW, Uri.parse(home))
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val openPending = PendingIntent.getActivity(
            context,
            id + 50000,
            destination,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification =
            if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(context, CHANNEL)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }.apply {

                setSmallIcon(android.R.drawable.ic_dialog_info)
                setContentTitle("Class starting: $title")
                setContentText("Tap to open your $platform class.")

                setStyle(
                    Notification.BigTextStyle().bigText(
                        "$title is scheduled now on $platform. Tap to open it."
                    )
                )

                setContentIntent(openPending)
                setAutoCancel(true)
                priority = Notification.PRIORITY_HIGH

            }.build()

        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager

        manager.notify(id, notification)
    }

    internal fun createChannel(context: Context) {

        if (Build.VERSION.SDK_INT >= 26) {

            val channel = NotificationChannel(
                CHANNEL,
                "Class meeting reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description =
                    "Reminders for Google Meet and Zoom classes"
            }

            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    internal fun rearmSaved(context: Context) {

        val prefs =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        prefs.all.forEach { (key, value) ->

            if (key.startsWith("class_") && value is String) {

                runCatching {
                    scheduleNext(context, JSONObject(value))
                }
            }
        }
    }

    internal fun fire(
        context: Context,
        intent: Intent
    ) {

        val id = intent.getIntExtra(EXTRA_ID, -1)
        if (id <= 0) return

        val title =
            intent.getStringExtra(EXTRA_TITLE) ?: "Your class"

        val platform =
            intent.getStringExtra(EXTRA_PLATFORM) ?: "Google Meet"

        val link =
            intent.getStringExtra(EXTRA_LINK) ?: ""

        showReminder(context, id, title, platform, link)

        val data = JSONObject().apply {
            put("id", id)
            put(
                "title",
                title
            )
            put(
                "day",
                intent.getIntExtra(EXTRA_DAY, Calendar.MONDAY)
            )
            put(
                "hour",
                intent.getIntExtra(EXTRA_HOUR, 9)
            )
            put(
                "minute",
                intent.getIntExtra(EXTRA_MINUTE, 0)
            )
            put("platform", platform)
            put("link", link)
        }

        scheduleNext(context, data)
    }
}

class ClassMeetingReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        when (intent.action) {

            "com.nemo.ai.CLASS_MEETING_FIRE" -> {
                ClassMeetingReminders.fire(context, intent)
            }

            Intent.ACTION_BOOT_COMPLETED -> {
                ClassMeetingReminders.rearmSaved(context)
            }
        }
    }
}
