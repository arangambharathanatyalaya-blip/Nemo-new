
package com.nemo.ai

import android.app.AlarmManager
import android.app.BroadcastReceiver
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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

    fun handle(context: Context, message: String): String? {

        val text = message.trim()

        if (
            !text.contains("remind me", true) &&
            !text.contains("schedule class", true) &&
            !text.contains("set a class reminder", true)
        ) return null

        val linkMatch =
            Regex("https?://[^\\s,]+", RegexOption.IGNORE_CASE)
                .find(text)
                ?: return "Please include your class link."

        val link = linkMatch.value.trimEnd('.', ')', ']')
        val uri = runCatching { Uri.parse(link) }.getOrNull()

        if (
            uri?.scheme !in listOf("http", "https") ||
            uri.host.isNullOrBlank()
        ) {
            return "Please provide a valid http or https class link."
        }

        val timeMatch = Regex(
            "\\b(1[0-2]|0?[1-9]|2[0-3]):([0-5][0-9])\\s*(AM|PM)?\\b",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return "Please include a time, such as 6:30 PM."

        var hour = timeMatch.groupValues[1].toInt()
        val minute = timeMatch.groupValues[2].toInt()
        val meridiem = timeMatch.groupValues[3].uppercase(Locale.ROOT)

        if (meridiem == "PM" && hour < 12) hour += 12
        if (meridiem == "AM" && hour == 12) hour = 0

        if (hour !in 0..23) {
            return "Please check the class time."
        }

        val calendar = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }

        val dateText = Regex(
            "\\b(today|tomorrow|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\\b",
            RegexOption.IGNORE_CASE
        ).find(text)?.value?.lowercase(Locale.ROOT)

        when (dateText) {

            "tomorrow" -> calendar.add(Calendar.DAY_OF_YEAR, 1)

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
                var add = (target - current + 7) % 7

                if (
                    add == 0 &&
                    calendar.timeInMillis <= System.currentTimeMillis()
                ) {
                    add = 7
                }

                calendar.add(Calendar.DAY_OF_YEAR, add)
            }
        }

        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            return "That time has passed. Please specify tomorrow or a future weekday."
        }

        val beforeLink =
            text.substring(0, text.indexOf(linkMatch.value))
                .trim()
                .trimEnd(',', '.')

        val prefix = Regex(
            "(?i)^.*?(?:remind me|schedule class|set a class reminder)\\s*:?\\s*"
        ).find(beforeLink)?.value ?: ""

        var details = beforeLink.removePrefix(prefix).trim()

        details = details.replace(timeMatch.value, " ", ignoreCase = true)

        if (!dateText.isNullOrBlank()) {
            details = details.replace(
                Regex("\\b${Regex.escape(dateText)}\\b", RegexOption.IGNORE_CASE),
                " "
            )
        }

        details = details
            .replace(
                Regex("(?i)\\bon\\s+[A-Za-z][A-Za-z0-9 ._-]*$"),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '-', ':')

        val title = details.ifBlank { "Your class" }
        val platform = uri.host ?: "class app"

        val id = UUID.randomUUID().hashCode()
            .let { if (it == Int.MIN_VALUE) 1 else kotlin.math.abs(it) }
            .coerceAtLeast(1)

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        prefs.edit().putString(
            "reminder_$id",
            "$title\n$platform\n$link"
        ).apply()

        val alarmIntent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id")
            putExtra(EXTRA_ID, id)
        }

        val pending = PendingIntent.getBroadcast(
            context,
            id,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val alarms =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        return try {

            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarms.canScheduleExactAlarms()
            ) {
                alarms.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pending
                )
            } else {
                alarms.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pending
                )
            }

            "One-time reminder saved for $title at " +
                String.format(
                    Locale.getDefault(),
                    "%02d:%02d",
                    hour,
                    minute
                ) +
                ". I'll notify you then."

        } catch (_: SecurityException) {

            prefs.edit().remove("reminder_$id").apply()

            "I couldn't schedule the reminder. Please allow Nemo's Alarms and reminders permission."
        }
    }

    internal fun deliver(context: Context, id: Int) {

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val saved = prefs.getString("reminder_$id", null) ?: return
        val parts = saved.split('\n')

        if (parts.size != 3) {
            prefs.edit().remove("reminder_$id").apply()
            return
        }

        val title = parts[0]
        val platform = parts[1]
        val link = parts[2]

        val openIntent = PendingIntent.getActivity(
            context,
            id,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(link)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                "Chat class reminders",
                NotificationManager.IMPORTANCE_HIGH
            )

            val manager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Class starting: $title")
            .setContentText("Tap to open $platform.")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.notify(id, notification)

        // Delete this one-time reminder after delivery.
        prefs.edit().remove("reminder_$id").apply()
    }
}

class ChatClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        if (
            intent.action ==
            "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE"
        ) {
            val id = intent.getIntExtra("chat_class_id", -1)

            if (id != -1) {
                ChatClassReminders.deliver(context, id)
            }
        }
    }
}
package com.nemo.ai

import android.app.AlarmManager
import android.app.BroadcastReceiver
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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

    fun handle(context: Context, message: String): String? {

        val text = message.trim()

        if (
            !text.contains("remind me", true) &&
            !text.contains("schedule class", true) &&
            !text.contains("set a class reminder", true)
        ) return null

        val linkMatch =
            Regex("https?://[^\\s,]+", RegexOption.IGNORE_CASE)
                .find(text)
                ?: return "Please include your class link."

        val link = linkMatch.value.trimEnd('.', ')', ']')
        val uri = runCatching { Uri.parse(link) }.getOrNull()

        if (
            uri?.scheme !in listOf("http", "https") ||
            uri.host.isNullOrBlank()
        ) {
            return "Please provide a valid http or https class link."
        }

        val timeMatch = Regex(
            "\\b(1[0-2]|0?[1-9]|2[0-3]):([0-5][0-9])\\s*(AM|PM)?\\b",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return "Please include a time, such as 6:30 PM."

        var hour = timeMatch.groupValues[1].toInt()
        val minute = timeMatch.groupValues[2].toInt()
        val meridiem = timeMatch.groupValues[3].uppercase(Locale.ROOT)

        if (meridiem == "PM" && hour < 12) hour += 12
        if (meridiem == "AM" && hour == 12) hour = 0

        if (hour !in 0..23) {
            return "Please check the class time."
        }

        val calendar = Calendar.getInstance().apply {
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }

        val dateText = Regex(
            "\\b(today|tomorrow|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)\\b",
            RegexOption.IGNORE_CASE
        ).find(text)?.value?.lowercase(Locale.ROOT)

        when (dateText) {

            "tomorrow" -> calendar.add(Calendar.DAY_OF_YEAR, 1)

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
                var add = (target - current + 7) % 7

                if (
                    add == 0 &&
                    calendar.timeInMillis <= System.currentTimeMillis()
                ) {
                    add = 7
                }

                calendar.add(Calendar.DAY_OF_YEAR, add)
            }
        }

        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            return "That time has passed. Please specify tomorrow or a future weekday."
        }

        val beforeLink =
            text.substring(0, text.indexOf(linkMatch.value))
                .trim()
                .trimEnd(',', '.')

        val prefix = Regex(
            "(?i)^.*?(?:remind me|schedule class|set a class reminder)\\s*:?\\s*"
        ).find(beforeLink)?.value ?: ""

        var details = beforeLink.removePrefix(prefix).trim()

        details = details.replace(timeMatch.value, " ", ignoreCase = true)

        if (!dateText.isNullOrBlank()) {
            details = details.replace(
                Regex("\\b${Regex.escape(dateText)}\\b", RegexOption.IGNORE_CASE),
                " "
            )
        }

        details = details
            .replace(
                Regex("(?i)\\bon\\s+[A-Za-z][A-Za-z0-9 ._-]*$"),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', '-', ':')

        val title = details.ifBlank { "Your class" }
        val platform = uri.host ?: "class app"

        val id = UUID.randomUUID().hashCode()
            .let { if (it == Int.MIN_VALUE) 1 else kotlin.math.abs(it) }
            .coerceAtLeast(1)

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        prefs.edit().putString(
            "reminder_$id",
            "$title\n$platform\n$link"
        ).apply()

        val alarmIntent = Intent(
            context,
            ChatClassReminderReceiver::class.java
        ).apply {
            action = ACTION_FIRE
            data = Uri.parse("nemo-chat-class://$id")
            putExtra(EXTRA_ID, id)
        }

        val pending = PendingIntent.getBroadcast(
            context,
            id,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val alarms =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        return try {

            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !alarms.canScheduleExactAlarms()
            ) {
                alarms.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pending
                )
            } else {
                alarms.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pending
                )
            }

            "One-time reminder saved for $title at " +
                String.format(
                    Locale.getDefault(),
                    "%02d:%02d",
                    hour,
                    minute
                ) +
                ". I'll notify you then."

        } catch (_: SecurityException) {

            prefs.edit().remove("reminder_$id").apply()

            "I couldn't schedule the reminder. Please allow Nemo's Alarms and reminders permission."
        }
    }

    internal fun deliver(context: Context, id: Int) {

        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val saved = prefs.getString("reminder_$id", null) ?: return
        val parts = saved.split('\n')

        if (parts.size != 3) {
            prefs.edit().remove("reminder_$id").apply()
            return
        }

        val title = parts[0]
        val platform = parts[1]
        val link = parts[2]

        val openIntent = PendingIntent.getActivity(
            context,
            id,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(link)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                "Chat class reminders",
                NotificationManager.IMPORTANCE_HIGH
            )

            val manager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }

        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Class starting: $title")
            .setContentText("Tap to open $platform.")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .setPriority(Notification.PRIORITY_HIGH)
            .build()

        val manager = context.getSystemService(
            Context.NOTIFICATION_SERVICE
        ) as NotificationManager

        manager.notify(id, notification)

        // Delete this one-time reminder after delivery.
        prefs.edit().remove("reminder_$id").apply()
    }
}

class ChatClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        if (
            intent.action ==
            "com.nemo.ai.CHAT_CLASS_REMINDER_FIRE"
        ) {
            val id = intent.getIntExtra("chat_class_id", -1)

            if (id != -1) {
                ChatClassReminders.deliver(context, id)
            }
        }
    }
}
