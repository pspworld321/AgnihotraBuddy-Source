package app.gahomatherapy.agnihotramitra.reciever

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.activity.MainActivity
import app.gahomatherapy.agnihotramitra.util.SetAlarm
import java.util.concurrent.atomic.AtomicBoolean

class AlarmReceiver : BroadcastReceiver() {
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var callingSetAlarm: SetAlarm

    override fun onReceive(context: Context, intent: Intent) {
        callingSetAlarm = SetAlarm()
        sharedPreferences =
            PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        val alarmTimeSaved = sharedPreferences.getInt("alarmtime", 0)
        Log.d("SUNSET", "Received $alarmTimeSaved")

        if (alarmTimeSaved > 0) {
            val pendingResult = goAsync()
            val finished = AtomicBoolean(false)
            val mainHandler = Handler(Looper.getMainLooper())
            val alarmDone = AtomicBoolean(false)
            val ringDone = AtomicBoolean(!sharedPreferences.getBoolean("ring", false))

            fun tryFinish() {
                if (alarmDone.get() && ringDone.get() && finished.compareAndSet(false, true)) {
                    try {
                        pendingResult.finish()
                    } catch (e: Exception) {
                        Log.w("AlarmReceiver", "Error finishing PendingResult: ${e.message}")
                    }
                }
            }

            // Safety timeout so BroadcastReceiver never exceeds system ANR window
            mainHandler.postDelayed({
                if (finished.compareAndSet(false, true)) {
                    try {
                        pendingResult.finish()
                    } catch (_: Exception) {
                    }
                }
            }, 8000L)

            showNotification(context)
            val shouldRing = sharedPreferences.getBoolean("ring", false)
            Log.d("SUNSET", "Received $shouldRing")
            if (shouldRing) {
                ringAlarm(context.applicationContext) {
                    ringDone.set(true)
                    tryFinish()
                }
            }
            callingSetAlarm.setalarm(context.applicationContext, alarmTimeSaved) {
                alarmDone.set(true)
                tryFinish()
            }
        }
    }

    private fun showNotification(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, "Channel6")
            .setSmallIcon(R.drawable.notificicon)
            .setContentTitle("Agnihotra Reminder")
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .setVibrate(longArrayOf(1000, 1000, 1000, 1000, 1000))
            .setLights(Color.RED, 3000, 3000)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setTimeoutAfter(7200000)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Channel1"
            val description = "Description"
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel("Channel6", name, importance).apply {
                this.description = description
            }
            val notificationManager =
                context.getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                Log.w("AlarmReceiver", "POST_NOTIFICATIONS permission not granted")
                return
            }
        }
        val notificationManagerCompat = NotificationManagerCompat.from(context)
        notificationManagerCompat.notify(6, builder.build())
    }

    private fun ringAlarm(context: Context, onFinished: () -> Unit) {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            val afd = context.resources.openRawResourceFd(R.raw.alarmbell)
            if (afd == null) {
                player.release()
                onFinished()
                return
            }
            afd.use {
                player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            player.setOnCompletionListener { mp ->
                runCatching { mp.release() }
                onFinished()
            }
            player.setOnErrorListener { mp, _, _ ->
                runCatching { mp.release() }
                onFinished()
                true
            }
            player.prepare()
            player.start()
        } catch (e: Exception) {
            Log.e("AlarmReceiver", "Error playing alarm bell: ${e.message}", e)
            runCatching { player.release() }
            onFinished()
        }
    }
}
