package app.gahomatherapy.agnihotramitra.activity

import android.Manifest
import android.app.AlarmManager
import android.app.ProgressDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.PreferenceManager
import app.gahomatherapy.agnihotramitra.BuildConfig
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.SettingsfileBinding
import app.gahomatherapy.agnihotramitra.db.DBhelper
import app.gahomatherapy.agnihotramitra.reciever.BootReceiver
import app.gahomatherapy.agnihotramitra.util.SetAlarm
import app.gahomatherapy.agnihotramitra.util.TimeApiCallback
import app.gahomatherapy.agnihotramitra.util.TimeApiFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SettingsActivity : AppCompatActivity(), TimeApiCallback {
    lateinit var editor: SharedPreferences.Editor
    lateinit var callSetAlarm: SetAlarm
    lateinit var sharedPreferences: SharedPreferences
    lateinit var binding: SettingsfileBinding  // ViewBinding class

    private lateinit var progressDialog: ProgressDialog
    private var isTimeSyncRunning = false
    private var suppressReminderListener = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) {
            Toast.makeText(this, "Notification permission is required for Agnihotra reminders", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Inflate the layout using ViewBinding
        binding = SettingsfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        callSetAlarm = SetAlarm()
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        editor = sharedPreferences.edit()

        progressDialog = ProgressDialog(this)

        // Call the API Fetcher
        binding.timeSync.setOnClickListener {
            if (!isTimeSyncRunning) {
                isTimeSyncRunning = true
                TimeApiFetcher(this, progressDialog, this).execute()
            }
        }

        val tvhom = binding.textViewhomeloc
        val homeloc = sharedPreferences.getInt("homelocation", 1)
        var homeLocation =
            sharedPreferences.getString("Location" + homeloc, "Home location not set")
        tvhom.text = homeLocation

        val remindersw = binding.switchcountd2
        val remindermsg = binding.tcv
        val checkforbell = binding.ringbellatalarmcheckbox

        if (sharedPreferences.getString("ReminderString", null) != null) {
            remindermsg.text = sharedPreferences.getString("ReminderString", null)
        }
        remindersw.isChecked = sharedPreferences.getBoolean("reminders", false)
        if (sharedPreferences.getBoolean("reminders", false)) {
            checkforbell.visibility = View.VISIBLE
            checkforbell.isChecked = sharedPreferences.getBoolean("ring", false)
        }

        checkforbell.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("ring", isChecked)
            editor.apply()
        }

        remindersw.setOnCheckedChangeListener { _, isChecked ->
            if (suppressReminderListener) return@setOnCheckedChangeListener

            fun setReminderSwitchSilent(checked: Boolean) {
                suppressReminderListener = true
                remindersw.isChecked = checked
                suppressReminderListener = false
            }

            if (isChecked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    if (!alarmManager.canScheduleExactAlarms()) {
                        try {
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:$packageName")
                            }
                            startActivity(intent)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val builder = AlertDialog.Builder(this@SettingsActivity, R.style.CustomAlertDialog)
                builder.setTitle("Set Reminder time in minutes")
                val input = EditText(this@SettingsActivity)
                input.inputType = InputType.TYPE_CLASS_NUMBER
                builder.setView(input)

                fun revertReminderState() {
                    setReminderSwitchSilent(false)
                    checkforbell.visibility = View.INVISIBLE
                    editor.putBoolean("reminders", false)
                    editor.putInt("alarmtime", 0)
                    editor.apply()
                }

                builder.setPositiveButton("OK") { _, _ ->
                    val strg = input.text.toString().trim()
                    val i = strg.toIntOrNull()
                    if (i == null || i !in 2..120) {
                        Toast.makeText(
                            applicationContext,
                            "Please enter time between 2-120 mins.",
                            Toast.LENGTH_SHORT
                        ).show()
                        revertReminderState()
                    } else {
                        val receiver = ComponentName(
                            applicationContext,
                            BootReceiver::class.java
                        )
                        applicationContext.packageManager.setComponentEnabledSetting(
                            receiver,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP
                        )
                        editor.putBoolean("reminders", true)
                        editor.putInt("alarmtime", i)
                        editor.apply()
                        checkforbell.visibility = View.VISIBLE
                        callSetAlarm.setalarm(applicationContext, i) { dateString ->
                            if (!isFinishing && !isDestroyed && dateString != null) {
                                remindermsg.text = "Next Reminder $dateString"
                            }
                        }
                    }
                }

                builder.setNegativeButton("Cancel") { dialog, _ ->
                    dialog.cancel()
                    revertReminderState()
                }

                builder.setOnCancelListener {
                    revertReminderState()
                }

                builder.show()
            } else {
                editor.putBoolean("reminders", false)
                editor.putInt("alarmtime", 0)
                editor.putString("ReminderString", getString(R.string.message_alarm))
                editor.apply()

                val receiver = ComponentName(
                    applicationContext,
                    BootReceiver::class.java
                )
                applicationContext.packageManager.setComponentEnabledSetting(
                    receiver,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )

                callSetAlarm.setalarm(applicationContext, 0) {}
                remindermsg.text = getString(R.string.message_alarm)
                checkforbell.visibility = View.INVISIBLE
            }
        }

        val resetbtn = binding.buttonreset
        resetbtn.setOnClickListener { resetcall() }

        val hours24 = binding.radioButton2
        hours24.isChecked = sharedPreferences.getBoolean("hours24", false)

        if (Locale.getDefault().language != "en" && Locale.getDefault().language != "hi") {
            hours24.visibility = View.GONE
            binding.messageClocky.visibility = View.GONE
        }

        val wake = binding.radioButton
        val meditation = binding.button3min
        val countdown = binding.switchcountd

        countdown.isChecked = sharedPreferences.getBoolean("countdown", false)
        wake.isChecked = sharedPreferences.getBoolean("Wakelock", false)
        meditation.isChecked = sharedPreferences.getBoolean("meditation", false)

        countdown.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("countdown", isChecked)
            editor.commit();
        }

        wake.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("Wakelock", isChecked)
            editor.commit();
        }

        hours24.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("hours24", isChecked)
            editor.apply()
        }

        meditation.setOnCheckedChangeListener { _, isChecked ->
            editor.putBoolean("meditation", isChecked)
            editor.commit();
        }


        val homebutton = binding.buttonsethome
        homebutton.setOnClickListener {
            val alertDialog = AlertDialog.Builder(this@SettingsActivity, R.style.CustomAlertDialog)
            val locationsname: MutableList<String?> = ArrayList()
            val slotIds = mutableListOf<Int>()

            for (slot in 1..3) {
                if (!sharedPreferences.getBoolean("Empty$slot", true)) {
                    locationsname.add(sharedPreferences.getString("Location$slot", "Location Not Set"))
                    slotIds.add(slot)
                }
            }
            val items = locationsname.toTypedArray<CharSequence?>()
            alertDialog.setTitle(R.string.title_sethomeloc)
            alertDialog.setItems(items) { _, which ->
                val selectedSlot = slotIds.getOrNull(which) ?: return@setItems
                editor.putInt("homelocation", selectedSlot).apply()

                tvhom.text = locationsname[which]
                if (sharedPreferences.getInt("alarmtime", 0) != 0 ||
                    sharedPreferences.getBoolean("reminders", false)
                ) {
                    callSetAlarm.setalarm(applicationContext, 0) {}
                    editor.putInt("alarmtime", 0)
                    editor.putBoolean("reminders", false)
                    editor.putString("ReminderString", getString(R.string.message_alarm))
                    editor.apply()
                    suppressReminderListener = true
                    remindersw.isChecked = false
                    suppressReminderListener = false
                    checkforbell.visibility = View.INVISIBLE
                    remindermsg.text = getString(R.string.message_alarm)
                    Toast.makeText(
                        this@SettingsActivity,
                        R.string.message_homelocchange,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            alertDialog.create().show()
        }
    }

    private fun resetcall() {
        val alertd = AlertDialog.Builder(this@SettingsActivity, R.style.CustomAlertDialog)
        alertd.setMessage(getString(R.string.reset_message))
        alertd.setPositiveButton(resources.getString(R.string.title_proceed)) { _, _ ->
            callSetAlarm.setalarm(applicationContext, 0) {}
            val editor = sharedPreferences.edit()
            editor.clear()
            editor.putInt("app_version_code", BuildConfig.VERSION_CODE)
            editor.apply()

            binding.textViewhomeloc.text = "Home location not set"
            suppressReminderListener = true
            binding.switchcountd2.isChecked = false
            suppressReminderListener = false
            binding.ringbellatalarmcheckbox.isChecked = false
            binding.ringbellatalarmcheckbox.visibility = View.INVISIBLE
            binding.tcv.text = getString(R.string.message_alarm)
            binding.radioButton.isChecked = false
            binding.radioButton2.isChecked = false
            binding.button3min.isChecked = false
            binding.switchcountd.isChecked = false

            val dBhelper = DBhelper(applicationContext, -1)
            CoroutineScope(Dispatchers.IO).launch {
                dBhelper.deleteAllRecords()
            }
            Toast.makeText(
                applicationContext,
                getString(R.string.reset_complete),
                Toast.LENGTH_SHORT
            ).show()
        }
        alertd.setNegativeButton(resources.getString(R.string.title_cancel)) { _, _ -> }
        alertd.create().show()
    }

    override fun onTimeApiResponse(timezone: String, datetime: String) {
        isTimeSyncRunning = false
        if (isFinishing || isDestroyed) return
        val serverMillis = parseUtcToMillis(datetime)
        val deviceMillis = System.currentTimeMillis()

        Log.d("TimeAPI", "Fetched UTC Time: $datetime, parsed millis: $serverMillis")
        Log.d("TimeAPI", "Device millis: $deviceMillis")

        if (serverMillis != null) {
            val diffMillis = Math.abs(deviceMillis - serverMillis)
            val diffSeconds = diffMillis / 1000
            Log.d("TimeAPI", "Time difference in seconds: $diffSeconds")

            // Allow up to 15 seconds difference for network round-trip latency on slow connections
            if (diffSeconds <= 15) {
                Toast.makeText(applicationContext, getString(R.string.sync_match), Toast.LENGTH_SHORT).show()
            } else {
                val diffMsg = if (diffSeconds < 60) {
                    "${getString(R.string.sync_unmatch)} (${diffSeconds}s difference)"
                } else {
                    val diffMin = diffSeconds / 60
                    "${getString(R.string.sync_unmatch)} (${diffMin}m difference)"
                }
                Toast.makeText(applicationContext, diffMsg, Toast.LENGTH_LONG).show()
            }
        } else {
            // Fallback to formatted string comparison if timestamp parsing could not resolve
            val localTime = convertUtcToDeviceTime(datetime)
            val currentDeviceTime = getCurrentDeviceTime()
            if (localTime == currentDeviceTime && localTime != "Invalid Time") {
                Toast.makeText(applicationContext, getString(R.string.sync_match), Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(applicationContext, getString(R.string.sync_unmatch), Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onTimeApiError(errorMessage: String) {
        isTimeSyncRunning = false
        if (isFinishing || isDestroyed) return
        Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show()
    }

    // Function to parse various UTC datetime string formats into epoch milliseconds
    fun parseUtcToMillis(utcTime: String): Long? {
        // Strip microsecond digits beyond 3 decimals (e.g. .8987329 -> .898)
        val cleaned = utcTime.replace(Regex("""\.(\d{3})\d+"""), ".$1")
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd'T'HH:mm:ss.SSSX",
            "yyyy-MM-dd'T'HH:mm:ssX"
        )

        for (format in formats) {
            try {
                val sdf = SimpleDateFormat(format, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val date = sdf.parse(cleaned)
                if (date != null) return date.time
            } catch (e: Exception) {
                // Ignore and try next format
            }
        }
        return null
    }

    // Function to Convert UTC Time to Device Time
    fun convertUtcToDeviceTime(utcTime: String): String {
        return try {
            val millis = parseUtcToMillis(utcTime) ?: return "Invalid Time"
            val localFormat = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.getDefault())
            localFormat.timeZone = TimeZone.getDefault()
            localFormat.format(Date(millis))
        } catch (e: Exception) {
            e.printStackTrace()
            "Invalid Time"
        }
    }

    // Function to Get Current Device Time
    fun getCurrentDeviceTime(): String {
        val localFormat = SimpleDateFormat("yyyy-MM-dd hh:mm a", Locale.getDefault())
        localFormat.timeZone = TimeZone.getDefault()
        return localFormat.format(Date()) // Returns current device time
    }
}
