
package com.nemo.ai

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.TimeZone

object NewYearReminder {

    private const val RC_EVE = 31001
    private const val RC_MORNING = 31002
    private const val ACTION = "com.nemo.ai.REMIND"
    private const val PREF_SENT = "newyear_morning_sent"

    private val zone = TimeZone.getTimeZone("Asia/Kolkata")

    private fun manager(c: Context): AlarmManager =
        c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pending(
        c: Context,
        code: Int,
        title: String,
        body: String
    ): PendingIntent {
        val intent = Intent(c, NemoAlarmReceiver::class.java)
            .setAction(ACTION)
            .putExtra("id", code)
            .putExtra("title", title)
            .putExtra("body", body)
            .putExtra("link", "")

        return PendingIntent.getBroadcast(
            c,
            code,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun at(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int
    ): Long {
        return Calendar.getInstance(zone).apply {
            clear()
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun schedule(
        c: Context,
        time: Long,
        pi: PendingIntent
    ) {
        if (time <= System.currentTimeMillis()) return

        val am = manager(c)

        try {
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !am.canScheduleExactAlarms()
            ) {
                am.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pi
                )
            } else {
                am.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pi
                )
            }
        } catch (_: Exception) {
            try {
                am.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    time,
                    pi
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun greeting(year: Int) =
        "🎊 Happy New Year $year!\n\n" +
        "May this year bring you happiness, good health, " +
        "knowledge and success.\n\n" +
        "இனிய ஆங்கிலப் புத்தாண்டு நல்வாழ்த்துகள்! 🌸"

    fun sync(c: Context) {
        val now = System.currentTimeMillis()

        val today = Calendar.getInstance(zone).apply {
            timeInMillis = now
        }

        val year = today.get(Calendar.YEAR)

        val isJan1 =
            today.get(Calendar.MONTH) == Calendar.JANUARY &&
            today.get(Calendar.DAY_OF_MONTH) == 1

        val morning = at(
            year,
            Calendar.JANUARY,
            1,
            6,
            30
        )

        val sent = Cfg.p(c).getBoolean(
            PREF_SENT + "_" + year,
            false
        )

        // If Nemo starts before 6:30 AM on January 1,
        // schedule today's greeting.
        if (isJan1 && now < morning) {
            schedule(
                c,
                morning,
                pending(
                    c,
                    RC_MORNING,
                    "🎉 Happy New Year $year!",
                    greeting(year)
                )
            )
            return
        }

        // If Nemo starts after 6:30 AM on January 1,
        // send the greeting once.
        if (isJan1 && !sent) {
            Reminders.fireReminder(
                c,
                Intent()
                    .putExtra("id", RC_MORNING)
                    .putExtra(
                        "title",
                        "🎉 Happy New Year $year!"
                    )
                    .putExtra("body", greeting(year))
                    .putExtra("link", "")
            )

            markDelivered(c, RC_MORNING)
            return
        }

        // Otherwise prepare the next New Year.
        val nextYear = year + 1

        schedule(
            c,
            at(
                nextYear - 1,
                Calendar.DECEMBER,
                31,
                20,
                0
            ),
            pending(
                c,
                RC_EVE,
                "🎆 Tomorrow is New Year's Day!",
                "Get ready to welcome $nextYear! 🎉"
            )
        )

        schedule(
            c,
            at(
                nextYear,
                Calendar.JANUARY,
                1,
                6,
                30
            ),
            pending(
                c,
                RC_MORNING,
                "🎉 Happy New Year $nextYear!",
                greeting(nextYear)
            )
        )
    }

    fun markDelivered(c: Context, id: Int) {
        if (id != RC_MORNING) return

        val year = Calendar.getInstance(zone)
            .get(Calendar.YEAR)

        Cfg.p(c).edit()
            .putBoolean(PREF_SENT + "_" + year, true)
            .apply()
    }

    fun cancel(c: Context) {
        manager(c).cancel(pending(c, RC_EVE, "", ""))
        manager(c).cancel(pending(c, RC_MORNING, "", ""))
    }
}
