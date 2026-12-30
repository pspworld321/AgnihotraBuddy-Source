package app.gahomatherapy.agnihotramitra.reciever

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.preference.PreferenceManager
import app.gahomatherapy.agnihotramitra.util.SetAlarm
import java.util.concurrent.atomic.AtomicBoolean

class BootReceiver : BroadcastReceiver() {
    private lateinit var setAlarm: SetAlarm
    private lateinit var sharedPreferences: SharedPreferences

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == "com.htc.intent.action.QUICKBOOT_POWERON"
        ) {
            sharedPreferences =
                PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            val isRemindersEnabled = sharedPreferences.getBoolean("reminders", false)
            val alarmTime = sharedPreferences.getInt("alarmtime", 0)
            if (isRemindersEnabled && alarmTime > 0) {
                val pendingResult = goAsync()
                val finished = AtomicBoolean(false)
                fun safeFinish() {
                    if (finished.compareAndSet(false, true)) {
                        try {
                            pendingResult.finish()
                        } catch (e: Exception) {
                            Log.w("BootReceiver", "Error finishing PendingResult: ${e.message}")
                        }
                    }
                }
                Handler(Looper.getMainLooper()).postDelayed({ safeFinish() }, 8000L)
                setAlarm = SetAlarm()
                setAlarm.setalarm(context.applicationContext, alarmTime) { safeFinish() }
            }
        }
    }
}
