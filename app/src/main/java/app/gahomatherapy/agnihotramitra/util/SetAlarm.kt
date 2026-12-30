package app.gahomatherapy.agnihotramitra.util

import android.app.AlarmManager
import android.app.AlarmManager.AlarmClockInfo
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.preference.PreferenceManager
import android.util.Log
import app.gahomatherapy.agnihotramitra.db.DBhelper
import app.gahomatherapy.agnihotramitra.reciever.AlarmReceiver
import app.gahomatherapy.agnihotramitra.reciever.BootReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class SetAlarm {
    private lateinit var alarmManager: AlarmManager
    private lateinit var editor: SharedPreferences.Editor
    private lateinit var sharedPreferences: SharedPreferences

    fun setalarm(context: Context, alarmTime: Int, callback: (String?) -> Unit): String? {
        sharedPreferences =
            PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        editor = sharedPreferences.edit()
        val homeLocation = sharedPreferences.getInt("homelocation", 1)
        var dateString: String? = null

        alarmManager =
            context.applicationContext.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val myIntent = Intent(context.applicationContext, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context.applicationContext, 66, myIntent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (alarmTime != 0) {
            if (!sharedPreferences.getBoolean("Empty$homeLocation", true)) {
                val dbHelper = DBhelper(context, homeLocation)
                val tzId = sharedPreferences.getString("TimezoneId$homeLocation", null)
                val locationZone = try {
                    if (!tzId.isNullOrBlank()) ZoneId.of(tzId) else ZoneId.systemDefault()
                } catch (e: Exception) {
                    ZoneId.systemDefault()
                }

                val dbDateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)
                val todayLocal = LocalDate.now(locationZone)
                val tomorrowLocal = todayLocal.plusDays(1)
                val date1 = todayLocal.format(dbDateFormatter)
                val dateNext = tomorrowLocal.format(dbDateFormatter)

                CoroutineScope(Dispatchers.IO).launch {
                    var resultDateString: String? = null
                    try {
                        val entryDate = dbHelper.getDate(date1)
                        val entryDateNext = dbHelper.getDate(dateNext)

                        if (entryDate != null) {
                            Log.d("SUNSET", "${entryDate.sunrise}  ${entryDate.sunset}")
                            Log.d("SUNSETNEXT", "${entryDateNext?.sunrise}  ${entryDateNext?.sunset}")

                            val sunriseMillis = ZonedDateTime.of(
                                todayLocal, LocalTime.parse(entryDate.sunrise), locationZone
                            ).toInstant().toEpochMilli()
                            val sunsetMillis = ZonedDateTime.of(
                                todayLocal, LocalTime.parse(entryDate.sunset), locationZone
                            ).toInstant().toEpochMilli()
                            val sunriseNextMillis = entryDateNext?.let {
                                ZonedDateTime.of(
                                    tomorrowLocal, LocalTime.parse(it.sunrise), locationZone
                                ).toInstant().toEpochMilli()
                            }

                            val currentTime = System.currentTimeMillis()
                            val alarmTimeToReduce = alarmTime * 60000L

                            var alarmTimeToSet: Long? = when {
                                (sunriseMillis - alarmTimeToReduce) > currentTime -> {
                                    Log.d("SUNSET", "in drise $currentTime $sunriseMillis $sunsetMillis $sunriseNextMillis")
                                    sunriseMillis
                                }
                                currentTime >= (sunriseMillis - alarmTimeToReduce) && currentTime < (sunsetMillis - alarmTimeToReduce) -> {
                                    Log.d("SUNSET", "in dset $currentTime $sunriseMillis $sunsetMillis $sunriseNextMillis")
                                    sunsetMillis
                                }
                                sunriseNextMillis != null -> {
                                    Log.d("SUNSET", "in drisenext")
                                    sunriseNextMillis
                                }
                                else -> {
                                    Log.w("SetAlarm", "Tomorrow's entry missing (last day of DB); cannot schedule next alarm")
                                    null
                                }
                            }

                            if (alarmTimeToSet != null) {
                                alarmTimeToSet -= alarmTimeToReduce
                                val displayFormatter = DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy", Locale.US)
                                resultDateString = Instant.ofEpochMilli(alarmTimeToSet)
                                    .atZone(ZoneId.systemDefault())
                                    .format(displayFormatter)
                                dateString = resultDateString
                                Log.d("SUNSET Alarm time", "Alarm time is set to $resultDateString")

                                sharedPreferences.edit().putString("ReminderString", resultDateString)
                                    .apply()

                                alarmManager.cancel(pendingIntent)
                                val alarmClockInfo = AlarmClockInfo(alarmTimeToSet, null)
                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        if (alarmManager.canScheduleExactAlarms()) {
                                            alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                                        } else {
                                            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarmTimeToSet, pendingIntent)
                                        }
                                    } else {
                                        alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                                    }
                                } catch (se: SecurityException) {
                                    Log.e("SetAlarm", "SecurityException setting alarm: ${se.message}")
                                    try {
                                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarmTimeToSet, pendingIntent)
                                    } catch (e: Exception) {
                                        Log.e("SetAlarm", "Fallback alarm failed: ${e.message}")
                                    }
                                }

                                // Enable BootReceiver so alarm is restored on reboot
                                val receiver = ComponentName(context.applicationContext, BootReceiver::class.java)
                                val pm = context.applicationContext.packageManager
                                pm.setComponentEnabledSetting(
                                    receiver,
                                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                                    PackageManager.DONT_KILL_APP
                                )
                            }
                        } else {
                            Log.w("SetAlarm", "No entry for $date1 at location $homeLocation")
                        }
                    } catch (e: Exception) {
                        Log.e("SetAlarm", "Error setting alarm in SetAlarm: ${e.message}", e)
                    } finally {
                        withContext(Dispatchers.Main) {
                            callback(resultDateString)
                        }
                    }
                }
            } else {
                callback(null)
            }
        } else {
            alarmManager.cancel(pendingIntent)
            val receiver = ComponentName(context.applicationContext, BootReceiver::class.java)
            val pm = context.applicationContext.packageManager
            pm.setComponentEnabledSetting(
                receiver,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            callback(null)
        }

        // Return null immediately, callback will provide the result once the coroutine finishes
        return null
    }

    fun findNextAgnihotra(context: Context) {
        // Implement this if necessary
    }
}
