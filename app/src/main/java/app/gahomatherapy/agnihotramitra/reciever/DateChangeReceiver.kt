package app.gahomatherapy.agnihotramitra.reciever

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import androidx.preference.PreferenceManager

class DateChangeReceiver : BroadcastReceiver() {

    private lateinit var sharedPreferences: SharedPreferences

    companion object {
        fun isAppRunning(context: Context, packageName: String): Boolean {
            val activityManager =
                context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val procInfos = activityManager.runningAppProcesses
            if (procInfos != null) {
                for (processInfo in procInfos) {
                    if (processInfo.processName == packageName) {
                        return true
                    }
                }
            }
            return false
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "android.intent.action.DATE_CHANGED") {
            sharedPreferences =
                PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            if (isAppRunning(context.applicationContext, "app.gahomatherapy.agnihotramitra")) {
                try {
                    val pm = context.packageManager
                    val launchIntent = pm.getLaunchIntentForPackage("app.gahomatherapy.agnihotramitra")
                    launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    launchIntent?.let {
                        context.startActivity(it)
                    }
                } catch (e: Exception) {
                    Log.e("DateChangeReceiver", "Failed to launch activity: ${e.message}")
                }
            }
        }
    }
}
