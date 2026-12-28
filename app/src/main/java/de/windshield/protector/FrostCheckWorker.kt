package de.windshield.protector

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit
import kotlin.math.min

class FrostCheckWorker(
    private val ctx: Context,
    params: WorkerParameters
) : Worker(ctx, params) {

    override fun doWork(): Result {
        val isSnooze = inputData.getBoolean(INPUT_IS_SNOOZE, false)
        if (!isSnooze) {
            scheduleNextEveningCheck(ctx, forceTomorrow = true)
        }

        val prefs = ctx.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val rawState = prefs.getString(MainActivity.KEY_STATE_JSON, null) ?: return Result.success()

        return try {
            val state = JSONObject(rawState)
            val settings = state.getJSONObject("settings")
            val runtime = state.optJSONObject("runtime") ?: JSONObject()

            val now = LocalDateTime.now()
            val window = computeNightWindow(now, settings)

            val webCovered = runtime.optString("coveredNightKey", "")
            val nativeCovered = prefs.getString(MainActivity.KEY_NATIVE_COVERED_NIGHT, "") ?: ""
            if (webCovered == window.nightKey || nativeCovered == window.nightKey) {
                return Result.success()
            }

            val useHome = settings.optBoolean("useHomeLocation", false)
            val homeObj = settings.optJSONObject("homeLocation")
            val locObj = if (useHome && homeObj != null) homeObj else settings.getJSONObject("gpsLocation")
            val lat = locObj.getDouble("lat")
            val lon = locObj.getDouble("lon")

            val weatherJson = fetchWeather(lat, lon)
            val hourly = weatherJson.getJSONObject("hourly")
            val sensIdx = settings.optInt("sensitivityIndex", 1)

            val eval = evaluate(hourly, window, sensIdx)
            if (eval != null && eval.risk != "none") {
                showFrostNotification(eval, window.nightKey)
            }
            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            Result.retry()
        }
    }

    private data class NightWindow(val start: LocalDateTime, val end: LocalDateTime, val nightKey: String)
    private data class EvalResult(val risk: String, val minGlassTemp: Double, val timeLabel: String)

    private fun computeNightWindow(now: LocalDateTime, settings: JSONObject): NightWindow {
        val today = now.toLocalDate()
        val todayDepTime = depTimeForDate(today, settings)
        val todayDep = LocalDateTime.of(today, todayDepTime)

        return if (now.isBefore(todayDep)) {
            val yesterday = today.minusDays(1)
            val nightKey = "${yesterday.year}-${yesterday.monthValue}-${yesterday.dayOfMonth}"
            NightWindow(now.truncatedTo(ChronoUnit.HOURS), todayDep, nightKey)
        } else {
            val tomorrow = today.plusDays(1)
            val tomDepTime = depTimeForDate(tomorrow, settings)
            val start = LocalDateTime.of(today, LocalTime.of(20, 0))
            val end = LocalDateTime.of(tomorrow, tomDepTime)
            val nightKey = "${today.year}-${today.monthValue}-${today.dayOfMonth}"
            NightWindow(start, end, nightKey)
        }
    }

    private fun depTimeForDate(date: LocalDate, settings: JSONObject): LocalTime {
        val separate = settings.optBoolean("separateWeekend", false)
        val day = date.dayOfWeek.value
        val str = if (separate && (day == 6 || day == 7)) {
            settings.optString("depWeekend", "09:00")
        } else {
            settings.optString("depWeekday", "07:15")
        }
        return try {
            LocalTime.parse(str)
        } catch (_: Exception) {
            LocalTime.of(7, 15)
        }
    }

    private fun fetchWeather(lat: Double, lon: Double): JSONObject {
        val urlStr = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&hourly=temperature_2m,dew_point_2m,soil_temperature_0cm,relative_humidity_2m&timezone=auto&forecast_days=2"
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        return conn.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    }

    private fun evaluate(hourly: JSONObject, window: NightWindow, sensIdx: Int): EvalResult? {
        val modMax = when (sensIdx) { 0 -> 2.0; 2 -> -1.5; else -> 0.5 }
        val highMax = when (sensIdx) { 0 -> 0.5; 2 -> -3.5; else -> -1.0 }

        val times = hourly.getJSONArray("time")
        val temps = hourly.getJSONArray("temperature_2m")
        val dews = hourly.getJSONArray("dew_point_2m")
        val soils = hourly.optJSONArray("soil_temperature_0cm")
        val hums = hourly.getJSONArray("relative_humidity_2m")

        var worstRisk = "none"
        var bestTemp = Double.MAX_VALUE
        var bestTime = ""

        for (i in 0 until times.length()) {
            val dt = LocalDateTime.parse(times.getString(i), DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            if (dt.isBefore(window.start) || dt.isAfter(window.end)) continue
            if (temps.isNull(i) || dews.isNull(i) || hums.isNull(i)) continue

            val t2m = temps.getDouble(i)
            val dew = dews.getDouble(i)
            val hum = hums.getDouble(i)
            val glassTemp = if (soils != null && !soils.isNull(i)) {
                min(t2m - 2.5, soils.getDouble(i))
            } else {
                t2m - 3.0
            }

            val moisture = (glassTemp <= dew) || (hum >= 85.0)
            val risk = if (!moisture) "none" else when {
                glassTemp <= highMax -> "high"
                glassTemp <= modMax -> "moderate"
                else -> "none"
            }

            if (risk == "high" && (worstRisk != "high" || glassTemp < bestTemp)) {
                worstRisk = "high"; bestTemp = glassTemp; bestTime = dt.toLocalTime().toString().take(5)
            } else if (risk == "moderate" && worstRisk != "high" && (worstRisk == "none" || glassTemp < bestTemp)) {
                worstRisk = "moderate"; bestTemp = glassTemp; bestTime = dt.toLocalTime().toString().take(5)
            }
        }

        return if (worstRisk == "none") null else EvalResult(worstRisk, bestTemp, bestTime)
    }

    private fun showFrostNotification(eval: EvalResult, nightKey: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Frost-Warnungen",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Abendliche Warnungen zum Abdecken der Windschutzscheibe"
        }
        manager.createNotificationChannel(channel)

        val tempStr = String.format("%.1f °C", eval.minGlassTemp).replace(".", ",")
        val title = if (eval.risk == "high") {
            "❄️ Hohe Frostgefahr – Scheibe abdecken!"
        } else {
            "⚠️ Leichte Reifgefahr heute Nacht"
        }
        val body = "Tiefste geschätzte Scheibentemperatur: $tempStr um ${eval.timeLabel} Uhr."

        val openIntent = Intent(ctx, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            ctx, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val coveredIntent = Intent(ctx, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_COVERED
            putExtra(NotificationActionReceiver.EXTRA_NIGHT_KEY, nightKey)
        }
        val coveredPending = PendingIntent.getBroadcast(
            ctx, 1, coveredIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(ctx, NotificationActionReceiver::class.java).apply {
            action = NotificationActionReceiver.ACTION_SNOOZE
        }
        val snoozePending = PendingIntent.getBroadcast(
            ctx, 2, snoozeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, "Erledigt / Abgedeckt", coveredPending)
            .addAction(0, "In 30 Min. erinnern", snoozePending)
            .build()

        NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "frost_alerts"
        const val NOTIFICATION_ID = 1001
        const val WORK_NAME_EVENING = "wp_evening_check"
        const val WORK_NAME_SNOOZE = "wp_snooze_check"
        const val INPUT_IS_SNOOZE = "is_snooze"

        fun scheduleNextEveningCheck(ctx: Context, forceTomorrow: Boolean = false) {
            val prefs = ctx.getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(MainActivity.KEY_STATE_JSON, null) ?: return
            val warnStr = JSONObject(raw).getJSONObject("settings").optString("warningTime", "20:00")
            val warnTime = try {
                LocalTime.parse(warnStr)
            } catch (_: Exception) {
                LocalTime.of(20, 0)
            }

            val now = LocalDateTime.now()
            var target = LocalDateTime.of(now.toLocalDate(), warnTime)
            if (forceTomorrow || !target.isAfter(now)) {
                target = target.plusDays(1)
            }
            val delayMin = Duration.between(now, target).toMinutes().coerceAtLeast(1)

            val req = OneTimeWorkRequestBuilder<FrostCheckWorker>()
                .setInitialDelay(delayMin, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()

            WorkManager.getInstance(ctx)
                .enqueueUniqueWork(WORK_NAME_EVENING, ExistingWorkPolicy.REPLACE, req)
        }

        fun scheduleSnooze30Min(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<FrostCheckWorker>()
                .setInitialDelay(30, TimeUnit.MINUTES)
                .setInputData(workDataOf(INPUT_IS_SNOOZE to true))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()

            WorkManager.getInstance(ctx)
                .enqueueUniqueWork(WORK_NAME_SNOOZE, ExistingWorkPolicy.REPLACE, req)
        }
    }
}
