package com.salat.reminder

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Salat {
    const val CHANNEL_ID = "salat_prayer_v1"

    // Batna, Algeria. Change these two numbers for another city.
    private val coords = Coordinates(35.5559, 6.1741)

    private fun timesFor(c: Calendar): PrayerTimes {
        val p = CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
        p.madhab = Madhab.SHAFI
        return PrayerTimes(coords, DateComponents.from(c.time), p)
    }

    fun listFor(c: Calendar): List<Pair<String, Date>> {
        val t = timesFor(c)
        return listOf(
            "الفجر" to t.fajr,
            "الظهر" to t.dhuhr,
            "العصر" to t.asr,
            "المغرب" to t.maghrib,
            "العشاء" to t.isha
        )
    }

    fun next(): Pair<String, Date> {
        val now = Date()
        for (d in 0..1) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, d)
            val found = listFor(c).firstOrNull { it.second.after(now) }
            if (found != null) return found
        }
        throw IllegalStateException("No next prayer")
    }

    fun schedule(ctx: Context) {
        val (name, time) = next()
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(ctx, AlarmReceiver::class.java).putExtra("name", name)
        val fire = PendingIntent.getBroadcast(
            ctx, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val show = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(time.time, show), fire)
    }

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val uri = Uri.parse("android.resource://${ctx.packageName}/raw/prayer_sound")
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val ch = NotificationChannel(CHANNEL_ID, "أوقات الصلاة", NotificationManager.IMPORTANCE_HIGH)
        ch.setSound(uri, attrs)
        nm.createNotificationChannel(ch)
    }

    fun notifyNow(ctx: Context, name: String) {
        createChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 3, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("حان وقت صلاة $name")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(1, n)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            Salat.notifyNow(ctx, intent.getStringExtra("name") ?: "")
            Salat.schedule(ctx)
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        try {
            Salat.schedule(ctx)
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            buildScreen()
        } catch (e: Throwable) {
            val tv = TextView(this)
            tv.text = "ERROR:\n" + android.util.Log.getStackTraceString(e)
            tv.textSize = 12f
            tv.setPadding(32, 96, 32, 32)
            setContentView(tv)
        }
    }

    private fun buildScreen() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        Salat.createChannel(this)
        Salat.schedule(this)

        val fmt = SimpleDateFormat("HH:mm", Locale.US)
        val today = Salat.listFor(Calendar.getInstance())
            .joinToString("\n\n") { "${it.first}   ${fmt.format(it.second)}" }
        val (nextName, nextTime) = Salat.next()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(48, 120, 48, 48)

        val title = TextView(this)
        title.text = "أوقات الصلاة - باتنة"
        title.textSize = 26f
        root.addView(title)

        val times = TextView(this)
        times.text = "\n$today\n"
        times.textSize = 22f
        root.addView(times)

        val nextView = TextView(this)
        nextView.text = "التالية: $nextName ${fmt.format(nextTime)}"
        nextView.textSize = 18f
        root.addView(nextView)

        val test = Button(this)
        test.text = "اختبار الإشعار"
        test.setOnClickListener { Salat.notifyNow(this, "(تجربة)") }
        root.addView(test)

        val battery = Button(this)
        battery.text = "إعدادات البطارية (اختر: بدون قيود)"
        battery.setOnClickListener {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        root.addView(battery)

        setContentView(root)
    }
}
