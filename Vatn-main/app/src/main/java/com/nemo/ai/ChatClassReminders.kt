
package com.nemo.ai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.Calendar
import java.util.Locale
import java.util.UUID

object ChatClassReminders {

    private const val PREFS = "nemo_chat_class_reminders"
    private const val CHANNEL = "nemo_chat_class_once"

    private const val ACTION_FIRE =
        "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE"

    private const val EXTRA_ID = "chat_class_id"
    private const val EXTRA_STAGE = "chat_class_stage"

    private const val STAGE_BEFORE = "before"
    private const val STAGE_START = "start"

    // Supports 10:25 AM, 10 25 AM, 10 AM and 22:25.
    private val timeRegex = Regex(
        """(?<!\d)(2[0-3]|1[0-9]|0?[0-9])(?:(?:\s*:\s*|\s+)([0-5][0-9]))?\s*(AM|PM)?\b""",
        RegexOption.IGNORE_CASE
    )

    fun handle(context: Context, message: String): String? {

        val text = message.trim()

        if (!Regex(
                """\bclass\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(text)
        ) return null

        val timeMatch = timeRegex.find(text)
            ?: return "Please include the class time, for example: Paatu class at 10:25 AM tomorrow."

        var hour = timeMatch.groupValues[1].toInt()

        val minute = timeMatch.groupValues[2]
            .takeIf { it.isNotBlank() }
            ?.toInt() ?: 0

        val meridiem = timeMatch.groupValues[3]
            .uppercase(Locale.ROOT)

        // Correct AM/PM conversion.
        when (meridiem) {
            "AM" -> {
                if (hour == 12) hour = 0
            }

            "PM" -> {
                if (hour < 12) hour += 12
            }

            else -> {
                // Without AM/PM, interpret as 24-hour time.
                // 10:25 = 10:25 AM
                // 22:25 = 10:25 PM
            }
        }

        if (hour !in 0..23) {
            return "Please check the class time."
        }

        val now = System.currentTimeMillis()

        val calendar = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }

        val dateText = Regex(
            """\b(today|tomorrow|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)?.value?.lowercase(Locale.ROOT)

        when (dateText) {

            "tomorrow" -> {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }

            "monday", "tuesday", "wednesday",
            "thursday", "friday", "saturday", "sunday" -> {

                val target = when (dateText) {
                    "sunday" -> Calendar.SUNDAY
                    "monday" -> Calendar.MONDAY
                    "tuesday" -> Calendar.TUESDAY
                    "wednesday" -> Calendar.WEDNESDAY
                    "thursday" -> Calendar.THURSDAY
                    "friday" -> Calendar.FRIDAY
                    else -> Calendar.SATURDAY
                }

                val current = calendar.get(Calendar.DAY_OF_WEEK)
                var days = (target - current + 7) % 7

                if (
                    days == 0 &&
                    calendar.timeInMillis <= now
                ) {
                    days = 7
                }

                calendar.add(Calendar.DAY_OF_YEAR, days)
            }
        }

        val classTime = calendar.timeInMillis

        if (classTime <= now) {
            return "That class time has already passed. Please give a future time."
        }

        // Extract class name.
        var className = text.substring(
            0,
            timeMatch.range.first
        )
            .replace(
                Regex("""(?i)^\s*(nemo[, ]*|please\s+)?"""),
                ""
            )
            .replace(
                Regex("""(?i)\s+at\s*$"""),
                ""
            )
            .trim(' ', ',', '-', ':')

        if (!className.contains("class", true)) {
            return "Please include the class name, for example: Mirudangam class at 10 AM tomorrow."
        }

        className = className
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Optional meeting link.
        val linkMatch = Regex(
            """https?://[^\s,]+""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val link = linkMatch?.value
            ?.trimEnd('.', ')', ']')
            ?: ""

        if (link.isNotBlank()) {
            val uri = Uri.parse(link)

            if (
                uri.scheme !in listOf("http", "https") ||
                uri.host.isNullOrBlank()
            ) {
                return "Please provide a valid class link."
            }
        }

        // Detect platform.
        val platformMatch = Regex(
            """(?i)\bon\s+(Google Meet|Zoom|Arattai)\b"""
        ).find(text)

        val platform = platformMatch
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?: "Online"

        val id = UUID.randomUUID().hashCode()
            .let {
                if (it == Int.MIN_VALUE) 1
                else kotlin.math.abs(it)
            }
            .coerceAtLeast(1)

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        prefs.edit().putString(
            "reminder_$id",
            "$className\n$platform\n$link\n$classTime"
        ).apply()

        val alarmManager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as AlarmManager

        val beforeTime = classTime - 15 * 60 * 1000L

        val beforeScheduled = scheduleAlarm(
            context,
            alarmManager,
            id,
            STAGE_BEFORE,
            maxOf(beforeTime, now)
        )

        val startScheduled = scheduleAlarm(
            context,
            alarmManager,
            id,
            STAGE_START,
            classTime
        )

        if (!beforeScheduled || !startScheduled) {

            cancelAlarm(context, id, STAGE_BEFORE)
            cancelAlarm(context, id, STAGE_START)

            prefs.edit()
                .remove("reminder_$id")
                .apply()

            return "Nemo couldn't schedule this class reminder. Please check Alarms and reminders permission."
        }

        val displayHour = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }

        val suffix = if (hour < 12) "AM" else "PM"

        val formattedTime = String.format(
            Locale.getDefault(),
            "%02d:%02d %s",
            displayHour,
            minute,
            suffix
        )

        val dateDescription = when (dateText) {
            "tomorrow" -> "tomorrow"
            null, "today" -> "today"
            else -> dateText.replaceFirstChar {
                it.uppercase()
            }
        }

        return "Class reminder saved! 🎓\n" +
            "$className\n" +
            "Time: $formattedTime ($dateDescription)\n" +
            "Platform: $platform\n\n" +
            "I'll notify you 15 minutes before the class and again when it starts."
    }

    private fun scheduleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        id: Int,
        stage: String,
        time: Long
    ): Boolean {

        val intent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id/$stage")
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_STAGE, stage)
        }

        val requestCode = if (stage == STAGE_BEFORE) {
            id
        } else {
            id xor 0x40000000
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        return try {

            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pendingIntent
                )
            } else {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pendingIntent
                )
            }

            true

        } catch (_: Exception) {
            false
        }
    }

    private fun cancelAlarm(
        context: Context,
        id: Int,
        stage: String
    ) {

        val requestCode = if (stage == STAGE_BEFORE) {
            id
        } else {
            id xor 0x40000000
        }

        val intent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id/$stage")
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or
                PendingIntent.FLAG_IMMUTABLE
        )

        pendingIntent?.let {
            val manager = context.getSystemService(
                Context.ALARM_SERVICE
            ) as AlarmManager

            manager.cancel(it)
            it.cancel()
        }
    }

    // Find the correct installed application.
    private fun getPlatformIntent(
        context: Context,
        platform: String,
        link: String
    ): Pair<Intent, Boolean> {

        if (link.isNotBlank()) {
            return Pair(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse(link)
                ),
                true
            )
        }

        val packages = when {
            platform.contains(
                "Google Meet",
                ignoreCase = true
            ) -> listOf(
                "com.google.android.apps.tachyon",
                "com.google.android.apps.meetings"
            )

            platform.contains(
                "Zoom",
                ignoreCase = true
            ) -> listOf(
                "us.zoom.videomeetings"
            )

            platform.contains(
                "Arattai",
                ignoreCase = true
            ) -> listOf(
                "com.aratai.chat"
            )

            else -> emptyList()
        }

        val packageManager = context.packageManager

        for (packageName in packages) {

            val launchIntent =
                packageManager.getLaunchIntentForPackage(
                    packageName
                )

            if (launchIntent != null) {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )

                return Pair(launchIntent, true)
            }
        }

        // If the platform app is unavailable, open Nemo.
        return Pair(
            Intent(
                context,
                MainActivity::class.java
            ).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            ),
            false
        )
    }

    internal fun deliver(
        context: Context,
        id: Int,
        stage: String
    ) {

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val saved = prefs.getString(
            "reminder_$id",
            null
        ) ?: return

        val parts = saved.split('\n')

        if (parts.size != 4) {
            prefs.edit()
                .remove("reminder_$id")
                .apply()
            return
        }

        val className = parts[0]
        val platform = parts[1]
        val link = parts[2]

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    "Chat class reminders",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val builder = if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        ) {
            Notification.Builder(context, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        // Both notifications can open the platform app,
        // even when no meeting URL was supplied.
        val (openIntent, appAvailable) = getPlatformIntent(
            context,
            platform,
            link
        )

        val contentIntent = PendingIntent.getActivity(
            context,
            id + if (stage == STAGE_BEFORE) {
                100000
            } else {
                200000
            },
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val notification = if (stage == STAGE_BEFORE) {

            builder
                .setSmallIcon(
                    android.R.drawable.ic_dialog_info
                )
                .setContentTitle("Class in 15 minutes 🎓")
                .setContentText(
                    "$className on $platform"
                )
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .build()

        } else {

            builder
                .setSmallIcon(
                    android.R.drawable.ic_dialog_info
                )
                .setContentTitle(
                    "Class starting now: $className"
                )
                .setContentText(
                    when {
                        link.isNotBlank() ->
                            "Tap to open your $platform class."

                        appAvailable ->
                            "Tap to open $platform."

                        else ->
                            "$platform is not installed. Tap to open Nemo."
                    }
                )
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .build()
        }

        manager.notify(
            if (stage == STAGE_BEFORE) id else id + 1,
            notification
        )

        if (stage == STAGE_START) {
            prefs.edit()
                .remove("reminder_$id")
                .apply()
        }
    }
}

class ChatClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(
        context: Context,
        intent: Intent
    ) {

        if (
            intent.action !=
            "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE"
        ) return

        val id = intent.getIntExtra(
            "chat_class_id",
            -1
        )

        val stage = intent.getStringExtra(
            "chat_class_stage"
        ) ?: return

        if (
            id != -1 &&
            stage in listOf("before", "start")
        ) {
            ChatClassReminders.deliver(
                context,
                id,
                stage
            )
        }
    }
}
