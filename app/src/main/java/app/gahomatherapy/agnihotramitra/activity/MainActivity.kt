package app.gahomatherapy.agnihotramitra.activity


import android.app.DatePickerDialog.OnDateSetListener
import android.app.ProgressDialog
import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.content.Intent
import android.content.SharedPreferences
import android.location.Geocoder
import android.location.LocationManager
import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.preference.PreferenceManager
import android.app.DatePickerDialog
import app.gahomatherapy.agnihotramitra.BuildConfig
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.ActivityMainBinding
import app.gahomatherapy.agnihotramitra.db.DBhelper
import app.gahomatherapy.agnihotramitra.model.Entrydate
import app.gahomatherapy.agnihotramitra.reciever.AlarmReceiver
import app.gahomatherapy.agnihotramitra.util.AgnihotraTimingCalculator
import app.gahomatherapy.agnihotramitra.util.QuerytoAPI
import app.gahomatherapy.agnihotramitra.util.SetAlarm
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val geocoderHandler = Handler(Looper.getMainLooper())
    private var currentlocation = 0
    private var SHOWING_FUTURE_DATE = false
    private var tz: String? = null
    private var CurrentSunrise: String? = null
    private var CurrentSunset: String? = null
    private var tzname: String? = null
    private var runnable: Runnable? = null
    private var simpleDateFormat1 =
        SimpleDateFormat("HH:mm:ss", Locale.US) // made it global to reduce load on runnable
    private var timetv: TextView? = null
    private var timecountdown: CountDownTimer? = null
    private var swahaCountdown: CountDownTimer? = null
    private var bellMediaPlayer: MediaPlayer? = null
    private lateinit var sharedPreferences: SharedPreferences
    private var latLng: LatLng? = null
    private var adrs: String? =
        null // Making them global due to hanlding of 900 request code activity...need to run preparedb twice...
    private var newname: String? = null
    private var useLocalTimingGeneration = false
    private var loadedDateStr: String? = null

    private lateinit var binding: ActivityMainBinding

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainlayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        checkNotificationPermission()

        // setContentView(R.layout.activity_main)
        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        if (savedInstanceState != null) {
            useLocalTimingGeneration = savedInstanceState.getBoolean("useLocalTimingGeneration", false)
            adrs = savedInstanceState.getString("pendingAdrs")
            if (savedInstanceState.getBoolean("hasPendingLatLng", false)) {
                latLng = LatLng(
                    savedInstanceState.getDouble("pendingLat"),
                    savedInstanceState.getDouble("pendingLng")
                )
            }
        }

        // Update app_version_code on install/update without destructively wiping data
        val lastVersion = sharedPreferences.getInt("app_version_code", 0)
        val currentVersion = BuildConfig.VERSION_CODE
        if (lastVersion < currentVersion) {
            sharedPreferences.edit().putInt("app_version_code", currentVersion).apply()
        }

        val infoimg = binding.imageViewinfo
        infoimg.setOnClickListener {
            val intent1 = Intent(
                applicationContext,
                InformationActivity::class.java
            )
            startActivity(intent1)
        }

        val tvd = binding.imvfuture
        tvd.setOnClickListener {
            Log.d("onCreate", "onCreate: ")
            if (sharedPreferences.getInt(
                    "Location",
                    0
                ) != 0 && !(sharedPreferences.getBoolean(
                    "Empty$currentlocation", true
                ))
            ) showdate()
        }

        currentlocation = sharedPreferences.getInt("homelocation", 0)

        val editor = sharedPreferences.edit()

        timetv = binding.textViewTime // Atomic Clock Display.
        val i1 = sharedPreferences.getInt("Location", 0)

        if (currentlocation == 0 && i1 != 0) {
            currentlocation = if (!sharedPreferences.getBoolean("Empty1", true)) 1
            else if (!sharedPreferences.getBoolean("Empty2", true)) 2
            else if (!sharedPreferences.getBoolean("Empty3", true)) 3
            else 0
        }

        if (i1 == 0) {
            binding.apply {
                textViewLocation.setText(R.string.message_location_not)
                textViewSunrise.visibility = View.INVISIBLE
                textViewSunset.visibility = View.INVISIBLE
                textViewTZ.visibility = View.INVISIBLE
            }
        }

        val Textviewrename = binding.textViewLocation
        Textviewrename.setOnClickListener { renameloc(0) }


        val imageView = binding.locationimg
        binding.settingIcon!!.setOnClickListener {
            if (sharedPreferences.getInt("Location", 0) != 0) {
                rendellocation()
            }
        }

        imageView.setOnClickListener { // Location Button Listener
            val i = sharedPreferences.getInt("Location", 0)
            if (i == 0) {
                runforlocation(0)
            } else {
                Showlocations()
            }
        }

        if (sharedPreferences.getInt("Run", 0) == 0) {  // First Run Preparation
            editor.putInt("Run", 1)
            editor.apply()
        } else if (sharedPreferences.getInt("Location", 0) != 0) {
            val homel = sharedPreferences.getInt("homelocation", 1)
            if (!sharedPreferences.getBoolean("Empty$homel", true)) {
                loadlocation(homel, null)
                Log.d("onCreate", "onCreate: ")
                //checkforupdate(8)
            } // Checking if data updatation needed for first location...the default one
            else Showlocations()
        }
        //timetv = findViewById(R.id.textViewTime);
    }


    private fun countdown() {
        lifecycleScope.launch(Dispatchers.Main) {
            val loc = currentlocation.takeIf { it in 1..3 } ?: sharedPreferences.getInt("homelocation", 1)
            val zoneId = getLocationZoneId(loc)
            val todayLocal = LocalDate.now(zoneId)
            val todayStr = todayLocal.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US))

            // Refresh displayed date and timings if midnight rolled over while app remained open
            if (!SHOWING_FUTURE_DATE && loc in 1..3 && loadedDateStr != null && loadedDateStr != todayStr) {
                loadlocation(loc, null, checkExpiration = false)
                return@launch
            }

            var risetime = CurrentSunrise
            var settime = CurrentSunset

            // If in-memory times are not yet loaded (e.g. cold start race condition), query DB directly
            if (risetime.isNullOrEmpty() || settime.isNullOrEmpty()) {
                val db = DBhelper(applicationContext, loc)
                val entry = withContext(Dispatchers.IO) { db.getDate(todayStr) }
                if (entry != null) {
                    CurrentSunrise = entry.sunrise
                    CurrentSunset = entry.sunset
                    risetime = CurrentSunrise
                    settime = CurrentSunset
                }
            }

            Log.d("countdown", "countdown: run")
            if (risetime.isNullOrEmpty() || settime.isNullOrEmpty()) {
                Log.d("countdown", "Timings not available in DB for today yet")
                return@launch  // Exit cleanly without showing misleading toast
            }

            try {
                val nowMillis = System.currentTimeMillis()
                val riseMillis = ZonedDateTime.of(todayLocal, LocalTime.parse(risetime), zoneId).toInstant().toEpochMilli()
                val setMillis = ZonedDateTime.of(todayLocal, LocalTime.parse(settime), zoneId).toInstant().toEpochMilli()

                if (nowMillis < riseMillis) {
                    Log.d("countdown", "countdown: 1")
                    countdowntimerstart(nowMillis, riseMillis)
                } else if (nowMillis < setMillis) {
                    Log.d("countdown", "countdown: 2")
                    countdowntimerstart(nowMillis, setMillis)
                } else {
                    Log.d("countdown", "countdown: 3")
                    val tomorrowLocal = todayLocal.plusDays(1)
                    val tomorrowStr = tomorrowLocal.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US))
                    val tomorrowEntry = withContext(Dispatchers.IO) {
                        DBhelper(applicationContext, loc).getDate(tomorrowStr)
                    }
                    val nextRiseTime = tomorrowEntry?.sunrise?.let {
                        runCatching { LocalTime.parse(it) }.getOrNull()
                    } ?: LocalTime.parse(risetime)
                    val nextRiseMillis = ZonedDateTime.of(tomorrowLocal, nextRiseTime, zoneId).toInstant().toEpochMilli()
                    countdowntimerstart(nowMillis, nextRiseMillis)
                }
            } catch (e: Exception) {
                Log.w("countdown", "Error parsing countdown timings: ${e.message}")
            }
        }
    }

    private fun countdowntimerstart(starttime: Long, endtime: Long) {
        // CountDownTimer timecountdown;
        val f: NumberFormat = DecimalFormat("00")
        val timer = endtime - starttime
        timecountdown = object : CountDownTimer(timer, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val hour = (millisUntilFinished / 3600000) % 24
                val min = (millisUntilFinished / 60000) % 60
                val sec = (millisUntilFinished / 1000) % 60

                timetv!!.text = f.format(hour) + ":" + f.format(min) + ":" + f.format(sec)
            }

            override fun onFinish() {
                if (isFinishing || isDestroyed) return
                if (sharedPreferences.getBoolean("meditation", false)) {
                    runCatching { bellMediaPlayer?.release() }
                    bellMediaPlayer = MediaPlayer.create(this@MainActivity, R.raw.bell)?.apply {
                        setOnCompletionListener { mp ->
                            runCatching { mp.release() }
                            if (bellMediaPlayer === mp) bellMediaPlayer = null
                        }
                        setOnErrorListener { mp, _, _ ->
                            runCatching { mp.release() }
                            if (bellMediaPlayer === mp) bellMediaPlayer = null
                            true
                        }
                        start()
                    }
                }

                swahaCountdown?.cancel()
                swahaCountdown = object : CountDownTimer(10000, 1000) {
                    override fun onTick(millisUntilFinished: Long) {
                        if (!isFinishing && !isDestroyed) {
                            timetv?.setText(R.string.title_Swaha)
                        }
                    }

                    override fun onFinish() {
                        swahaCountdown = null
                        if (isFinishing || isDestroyed) return
                        if (!sharedPreferences.getBoolean("Wakelock", false)) {
                            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        }
                        if (sharedPreferences.getBoolean("countdown", false)) {
                            countdown()
                        } else {
                            runnable?.let { handler.postDelayed(it, 1000) }
                        }
                    }
                }.start()
            }
        }.start()
    }


    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val inflater = menuInflater
        inflater.inflate(R.menu.menusettings, menu)
        return super.onCreateOptionsMenu(menu)
    }

    override fun onPause() {
        super.onPause()
        if (runnable != null) {
            handler.removeCallbacks(runnable!!)
        }
        timecountdown?.cancel()
        swahaCountdown?.cancel()
        swahaCountdown = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        geocoderHandler.removeCallbacksAndMessages(null)
        timecountdown?.cancel()
        timecountdown = null
        swahaCountdown?.cancel()
        swahaCountdown = null
        runCatching { bellMediaPlayer?.release() }
        bellMediaPlayer = null
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        sethomelocation() // To check if home location is not set and set it to next available location.
        val isCountdownEnabled = sharedPreferences.getBoolean("countdown", false)
        val locationSet = sharedPreferences.getInt("Location", 0) != 0

        if (isCountdownEnabled && locationSet) {
            if (runnable != null) {
                handler.removeCallbacks(runnable!!)
                runnable = null
            } else {
                Log.w("MainActivity", "Runnable is null, skipping handler removal.")
            }
            handler.removeCallbacksAndMessages(null)
            if (!SHOWING_FUTURE_DATE) {
                if (timecountdown != null) {
                    timecountdown!!.cancel()
                    timecountdown = null
                }
                countdown() // Start countdown on resume if activated
            }
        } else {
            if (timecountdown != null) {
                timecountdown!!.cancel()
                timecountdown = null
                Log.d("onResume", "onResume: run cancel")
            }
            // Start updating current time only if countdown is not running
            handler.removeCallbacksAndMessages(null) // Ensure all previous callbacks are cleared
            handler.postDelayed(object : Runnable {
                override fun run() {
                    runnable = this
                    timetv!!.text = simpleDateFormat1.format(Calendar.getInstance().time)
                    handler.postDelayed(this, 1000)
                }
            }, 1000)
        }

        if (sharedPreferences!!.getInt("Location", 0) != 0) {
            formatSunriseSunsetViews()
        } else {
            binding.apply {
                textViewLocation.setText(R.string.message_location_not)
                textViewSunrise.visibility = View.INVISIBLE
                textViewSunset.visibility = View.INVISIBLE
                textViewTZ.visibility = View.INVISIBLE
                settingIcon!!.visibility = View.INVISIBLE
            }
        }

        if (sharedPreferences!!.getBoolean(
                "Wakelock",
                false
            )
        ) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (currentlocation == 0 && !SHOWING_FUTURE_DATE) {
            val simpleDateFormat = SimpleDateFormat("dd MMMM yyyy", Locale.ENGLISH)
            binding.textViewdate.text = simpleDateFormat.format(Calendar.getInstance().time)
        }
        val decorView = window.decorView
        var uiOptions = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
            uiOptions = View.SYSTEM_UI_FLAG_FULLSCREEN
        }
        decorView.systemUiVisibility = uiOptions
        if (currentlocation != 0 && !SHOWING_FUTURE_DATE) loadlocation(currentlocation, null)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_CANCELED) return
        if ((requestCode == 420) && data != null) { //&& resultCode!=0) {
            Log.d("onActivityResult", "onActivityResult: 0")
            latLng = LatLng(
                data.getDoubleExtra("Latitude", 23.0),
                data.getDoubleExtra("Longitude", 78.0)
            )
            val locationName = data.getStringExtra("LocationName")
            if (!locationName.isNullOrEmpty() && locationName != getString(R.string.message_location_notfound)) {
                adrs = locationName
                if (BuildConfig.ENABLE_LOCAL_TIMING_GENERATION || isNetworkAvailable) {
                    PrepareDB(latLng!!.latitude, latLng!!.longitude, adrs, 0)
                } else Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
            } else {
                fetchAddressAndPrepareDB(latLng!!.latitude, latLng!!.longitude, 0)
            }
        } else if (requestCode == 900 && data != null && resultCode != 0) {  // from Dialog Time Zone
            Log.d("onActivityResult", "onActivityResult: 1")
            tz = data.getStringExtra("tz")
            tzname = data.getStringExtra("tzname")
            if (latLng != null) {
                PrepareDB(latLng!!.latitude, latLng!!.longitude, adrs, 1) //1 for 900 activity run
            }
        } else if (requestCode == 500 && data != null && resultCode != 0) {  // update
            Log.d("onActivityResult", "onActivityResult: 2")
            val lats = data.getDoubleExtra("Latitude", 23.0)
            val longs = data.getDoubleExtra("Longitude", 78.0)
            PrepareDB(lats, longs, adrs, 3) //3 for 500 activity / OLD CELL
        } else if (data != null && resultCode == 210) {
            Log.d("onActivityResult", "onActivityResult: 3")
            latLng = LatLng(
                data.getDoubleExtra("Latitude", 23.0),
                data.getDoubleExtra("Longitude", 78.0)
            )
            fetchAddressAndPrepareDB(latLng!!.latitude, latLng!!.longitude, 0)
        } else {
            Toast.makeText(this, R.string.message_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchAddressAndPrepareDB(lat: Double, lng: Double, runcode: Int) {
        if (!isNetworkAvailable) {
            if (BuildConfig.ENABLE_LOCAL_TIMING_GENERATION) {
                adrs = String.format(Locale.US, "%.4f, %.4f", lat, lng)
                PrepareDB(lat, lng, adrs, runcode)
            } else {
                Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
            }
            return
        }

        val locatingToast = Toast.makeText(this, R.string.finding_address, Toast.LENGTH_SHORT)
        locatingToast.show()

        var handled = false
        fun onAddressResolved(addr: String) {
            if (handled) return
            handled = true
            locatingToast.cancel()
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    adrs = addr
                    PrepareDB(lat, lng, adrs, runcode)
                }
            }
        }

        // 5.0s fallback on a dedicated handler so onResume() never cancels this timeout
        geocoderHandler.postDelayed({
            if (!handled) {
                onAddressResolved(getString(R.string.message_location_notfound))
            }
        }, 5000)

        val geocoder = Geocoder(this@MainActivity, Locale.getDefault())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<android.location.Address>) {
                        val addr = addresses.firstOrNull()?.getAddressLine(0)
                            ?: getString(R.string.message_location_notfound)
                        onAddressResolved(addr)
                    }

                    override fun onError(errorMessage: String?) {
                        onAddressResolved(getString(R.string.message_location_notfound))
                    }
                })
            } catch (e: Exception) {
                onAddressResolved(getString(R.string.message_location_notfound))
            }
        } else {
            CoroutineScope(Dispatchers.IO).launch {
                val addr = try {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(lat, lng, 1)
                    addresses?.firstOrNull()?.getAddressLine(0)
                        ?: getString(R.string.message_location_notfound)
                } catch (e: Exception) {
                    getString(R.string.message_location_notfound)
                }
                onAddressResolved(addr)
            }
        }
    }

    private val isNetworkAvailable: Boolean
        get() {
            val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

    private fun generate300DayDateStrings(zoneId: ZoneId = ZoneId.systemDefault()): Array<String?> {
        val formatter = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US)
        val baseDate = LocalDate.now(zoneId)
        // 5 chunks covering a full leap year plus yesterday buffer (-1..366 days, 368 days total)
        val dayOffsets = intArrayOf(-1, 80, 160, 240, 320, 366)
        return Array(dayOffsets.size) { i ->
            baseDate.plusDays(dayOffsets[i].toLong()).format(formatter)
        }
    }

    private fun resolveZoneId(timezoneId: String?): ZoneId {
        return try {
            if (!timezoneId.isNullOrBlank()) ZoneId.of(timezoneId) else ZoneId.systemDefault()
        } catch (e: Exception) {
            ZoneId.systemDefault()
        }
    }

    private fun formatCoordinatesLabel(lat: Double, lon: Double): String {
        val latDir = if (lat >= 0) "N" else "S"
        val lonDir = if (lon >= 0) "E" else "W"
        return String.format(Locale.US, "%.4f°%s, %.4f°%s", kotlin.math.abs(lat), latDir, kotlin.math.abs(lon), lonDir)
    }

    private fun openUrlSafely(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No browser app found to open link.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, R.string.message_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun PrepareDB(lats: Double, longs: Double, Address: String?, runcode: Int) {
        val lat = lats
        val longi = longs
        val Address1 = Address

        Log.d("PrepareDB", "PrepareDB: $runcode")

        val stringsarray = generate300DayDateStrings()

        var locatowrite = 0
        if (runcode == 2 && currentlocation in 1..3) {
            // Updating existing location
            locatowrite = currentlocation
        } else if (sharedPreferences.getBoolean("Empty1", true)) locatowrite = 1
        else if (sharedPreferences.getBoolean("Empty2", true)) locatowrite = 2
        else if (sharedPreferences.getBoolean("Empty3", true)) locatowrite = 3
        else if (currentlocation in 1..3) {
            // Overwriting current location if full
            locatowrite = currentlocation
        }

        val loc1 = locatowrite
        if (loc1 == 0) {
            Toast.makeText(this, "Maximum 3 locations allowed. Please delete a location first.", Toast.LENGTH_LONG).show()
            return
        }

        if (runcode == 0 || runcode == 3) {
            if (BuildConfig.ENABLE_LOCAL_TIMING_GENERATION) {
                showTimingSourceDialog(loc1, lat, longi, Address1, stringsarray)
            } else {
                useLocalTimingGeneration = false
                showTimezoneConfirmDialog(loc1, lat, longi, Address1, stringsarray)
            }
        } else if ((runcode == 1 || runcode == 2) && !Address1.isNullOrEmpty()) {  // Call from Timezone Change or Update
            if (tz != null) {
                startTimingsDownload(loc1, lat, longi, Address1, tz!!, tzname ?: tz!!, stringsarray)
            }
        }
    }

    private fun showTimingSourceDialog(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        dateStrings: Array<String?>
    ) {
        val options = arrayOf<CharSequence>(
            getString(R.string.title_generate_locally),
            getString(R.string.title_download_homatherapie)
        )
        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle(R.string.title_choose_timing_source)
            .setItems(options) { _, which ->
                val chooseLocal = (which == 0)
                if (!chooseLocal && !isNetworkAvailable) {
                    Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
                    return@setItems
                }
                useLocalTimingGeneration = chooseLocal
                showTimezoneConfirmDialog(loc1, lat, longi, address, dateStrings)
            }
            .create()
            .show()
    }

    private fun showTimezoneConfirmDialog(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        dateStrings: Array<String?>
    ) {
        val ad = AlertDialog.Builder(this, R.style.CustomAlertDialog)
        ad.setTitle(R.string.message_tz)
        // Force Locale.ENGLISH so the timezone display name is always in English,
        // regardless of device language (e.g. avoids "Mitteleuropäische Zeit" on German phones).
        val defaultTz = TimeZone.getDefault()
        val defaultTzDisplayName = defaultTz.getDisplayName(false, TimeZone.LONG, Locale.ENGLISH)
        ad.setMessage("$defaultTzDisplayName (${defaultTz.id})")
        ad.setPositiveButton(R.string.title_confirm) { _, _ ->
            tz = defaultTz.id
            tzname = defaultTzDisplayName
            startTimingsDownload(loc1, lat, longi, address, tz!!, tzname!!, dateStrings)
        }
        ad.setNegativeButton(R.string.title_changetz) { _, _ ->
            val intent = Intent(this@MainActivity, DialogTimeZone::class.java)
            startActivityForResult(intent, 900)
        }
        ad.create().show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("useLocalTimingGeneration", useLocalTimingGeneration)
        outState.putString("pendingAdrs", adrs)
        latLng?.let {
            outState.putBoolean("hasPendingLatLng", true)
            outState.putDouble("pendingLat", it.latitude)
            outState.putDouble("pendingLng", it.longitude)
        }
    }

    private fun isTimezonePlausible(longitude: Double, timezoneId: String): Boolean {
        return try {
            val tz = TimeZone.getTimeZone(timezoneId)
            val tzOffsetHours = tz.rawOffset / (1000.0 * 60 * 60)
            val solarOffsetHours = longitude / 15.0
            val diff = Math.abs(tzOffsetHours - solarOffsetHours)
            diff <= 4.5
        } catch (e: Exception) {
            true
        }
    }

    private fun startTimingsDownload(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        timezoneId: String,
        timezoneName: String,
        dateStrings: Array<String?>
    ) {
        val shouldGenerateLocally =
            BuildConfig.ENABLE_LOCAL_TIMING_GENERATION && useLocalTimingGeneration

        if (!shouldGenerateLocally && !isNetworkAvailable) {
            Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
            return
        }

        if (!isTimezonePlausible(longi, timezoneId)) {
            val warnDialog = AlertDialog.Builder(this, R.style.CustomAlertDialog)
            warnDialog.setTitle("Timezone Warning")
            warnDialog.setMessage(
                "The selected timezone ($timezoneName) does not appear to match this location's geographic position.\n\nAgnihotra timings will be incorrect if the timezone is wrong. Do you want to change it?"
            )
            warnDialog.setPositiveButton("Change Timezone") { _, _ ->
                val intent = Intent(this@MainActivity, DialogTimeZone::class.java)
                startActivityForResult(intent, 900)
            }
            warnDialog.setNegativeButton("Proceed Anyway") { _, _ ->
                proceedWithTimingSelection(loc1, lat, longi, address, timezoneId, timezoneName, dateStrings, shouldGenerateLocally)
            }
            warnDialog.create().show()
            return
        }

        proceedWithTimingSelection(loc1, lat, longi, address, timezoneId, timezoneName, dateStrings, shouldGenerateLocally)
    }

    private fun proceedWithTimingSelection(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        timezoneId: String,
        timezoneName: String,
        dateStrings: Array<String?>,
        generateLocally: Boolean
    ) {
        if (generateLocally) {
            executeLocalTimingsGeneration(loc1, lat, longi, address, timezoneId, timezoneName)
        } else {
            executeTimingsDownload(loc1, lat, longi, address, timezoneId, timezoneName, dateStrings)
        }
    }

    private fun executeLocalTimingsGeneration(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        timezoneId: String,
        timezoneName: String
    ) {
        val progressDialog = ProgressDialog(this@MainActivity).apply {
            setProgressStyle(ProgressDialog.STYLE_SPINNER)
            setMessage(getString(R.string.message_generating_local))
            isIndeterminate = true
            setCancelable(false)
        }
        try {
            if (!isFinishing && !isDestroyed) progressDialog.show()
        } catch (e: Exception) {
            Log.w("MainActivity", "Could not show local generation dialog: ${e.message}")
        }

        lifecycleScope.launch {
            val totalAdded = withContext(Dispatchers.Default) {
                val entries = AgnihotraTimingCalculator.generateFullYearDays(
                    locationId = loc1,
                    lat = lat,
                    lon = longi,
                    timezoneId = timezoneId
                )
                if (entries.isEmpty()) {
                    0
                } else {
                    withContext(Dispatchers.IO) {
                        val dbHelper = DBhelper(this@MainActivity, loc1)
                        dbHelper.replaceLocationDates(entries).getOrDefault(0)
                    }
                }
            }

            try {
                if (progressDialog.isShowing && !isFinishing && !isDestroyed) {
                    progressDialog.dismiss()
                }
            } catch (e: Exception) {
                Log.w("MainActivity", "Error dismissing local generation dialog: ${e.message}")
            }

            if (isFinishing || isDestroyed) return@launch

            if (totalAdded > 0) {
                onTimingsReady(loc1, lat, longi, address, timezoneId, timezoneName, totalAdded, isLocal = true)
            } else {
                Toast.makeText(this@MainActivity, R.string.message_local_generation_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun executeTimingsDownload(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        timezoneId: String,
        timezoneName: String,
        dateStrings: Array<String?>
    ) {
        val locationZone = resolveZoneId(timezoneId)
        val effectiveDateStrings = generate300DayDateStrings(locationZone)
        val dbDateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)
        val todayLocal = LocalDate.now(locationZone)
        val requiredDates = setOf(
            todayLocal.format(dbDateFmt),
            todayLocal.plusDays(7).format(dbDateFmt)
        )

        val queries = mutableListOf<String>()
        val encodedTz = URLEncoder.encode(timezoneId, "UTF-8")
        // Protect against server PHP bug where lon_deg=0.0 returns null
        val safeLongi = if (Math.abs(longi) < 0.0001) 0.0001 else longi

        for (i in 1 until effectiveDateStrings.size) {
            val startD = URLEncoder.encode(effectiveDateStrings[i - 1] ?: continue, "UTF-8")
            val endD = URLEncoder.encode(effectiveDateStrings[i] ?: continue, "UTF-8")
            val q = "lat_deg=$lat&lon_deg=$safeLongi&timeZoneId=$encodedTz&date=$startD&end_date=$endD"
            queries.add(q)
        }

        // Always create a fresh ProgressDialog to prevent reused 100% bugs
        val freshDialog = ProgressDialog(this@MainActivity)

        QuerytoAPI.downloadAllChunks(
            context = this@MainActivity,
            locationNum = loc1,
            progressDialog = freshDialog,
            queryStrings = queries,
            requiredDates = requiredDates
        ) { success, totalAdded ->
            if (isFinishing || isDestroyed) return@downloadAllChunks
            if (success) {
                onTimingsReady(loc1, lat, longi, address, timezoneId, timezoneName, totalAdded, isLocal = false)
            } else if (BuildConfig.ENABLE_LOCAL_TIMING_GENERATION) {
                AlertDialog.Builder(this@MainActivity, R.style.CustomAlertDialog)
                    .setTitle(R.string.title_download_failed)
                    .setMessage(R.string.message_download_failed_fallback)
                    .setPositiveButton(R.string.title_generate_locally) { _, _ ->
                        executeLocalTimingsGeneration(loc1, lat, longi, address, timezoneId, timezoneName)
                    }
                    .setNegativeButton(R.string.title_cancel, null)
                    .create()
                    .show()
            }
        }
    }

    private fun onTimingsReady(
        loc1: Int,
        lat: Double,
        longi: Double,
        address: String?,
        timezoneId: String,
        timezoneName: String,
        totalAdded: Int,
        isLocal: Boolean
    ) {
        val notFoundStr = getString(R.string.message_location_notfound)
        val safeAddress = address?.trim()
            ?.takeUnless { it.isEmpty() || it.equals(notFoundStr, ignoreCase = true) }
            ?: formatCoordinatesLabel(lat, longi)
        val editor = sharedPreferences.edit()
        editor.remove("last_expiring_dialog_$loc1")
        if (sharedPreferences.getBoolean("Empty$loc1", true)) {
            editor.putInt("Location", sharedPreferences.getInt("Location", 0) + 1)
        }
        when (loc1) {
            1 -> {
                editor.putString("Location1", safeAddress)
                editor.putString("Timezone1", timezoneName)
                editor.putString("TimezoneId1", timezoneId)
                editor.putLong("Latitude1", java.lang.Double.doubleToRawLongBits(lat))
                editor.putLong("Longitude1", java.lang.Double.doubleToRawLongBits(longi))
                editor.putBoolean("Empty1", false)
            }
            2 -> {
                editor.putString("Location2", safeAddress)
                editor.putString("Timezone2", timezoneName)
                editor.putString("TimezoneId2", timezoneId)
                editor.putLong("Latitude2", java.lang.Double.doubleToRawLongBits(lat))
                editor.putLong("Longitude2", java.lang.Double.doubleToRawLongBits(longi))
                editor.putBoolean("Empty2", false)
            }
            3 -> {
                editor.putString("Location3", safeAddress)
                editor.putString("Timezone3", timezoneName)
                editor.putString("TimezoneId3", timezoneId)
                editor.putLong("Latitude3", java.lang.Double.doubleToRawLongBits(lat))
                editor.putLong("Longitude3", java.lang.Double.doubleToRawLongBits(longi))
                editor.putBoolean("Empty3", false)
            }
        }
        // If homelocation was never set (e.g. after an update reset clears all prefs),
        // set it to this new location so the main screen shows timings on next launch.
        if (sharedPreferences.getInt("homelocation", 0) == 0) {
            editor.putInt("homelocation", loc1)
        }
        editor.apply()

        val msg = if (isLocal) {
            "Timings generated locally ($totalAdded days)"
        } else {
            "Timings downloaded successfully ($totalAdded days)"
        }
        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()

        currentlocation = loc1
        loadlocation(loc1, null, checkExpiration = false)
    }

    private fun runforlocation(runcode: Int) {  // to add location
        val alertDialog = AlertDialog.Builder(this, R.style.CustomAlertDialog)

        val items = arrayOf<CharSequence>(
            getString(R.string.title_Use_Maps), getString(R.string.title_Manually)
        )
        alertDialog.setItems(items, object : DialogInterface.OnClickListener {
            override fun onClick(dialog: DialogInterface, which: Int) {
                when (which) {
                    1 -> {
                        val intent = Intent(
                            applicationContext,
                            ManualEntry::class.java
                        )
                        startActivityForResult(intent, 420)
                    }

                    0 -> if (isNetworkAvailable) {
                        val manager = getSystemService(LOCATION_SERVICE) as LocationManager
                        if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) { //&& !manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                            Toast.makeText(
                                this@MainActivity,
                                R.string.message_no_gps,
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val intent2 = Intent(
                                applicationContext,
                                MapsActivity::class.java
                            )
                            startActivityForResult(intent2, 420) //429
                        }
                    } else Toast.makeText(
                        applicationContext,
                        R.string.message_no_internet,
                        Toast.LENGTH_SHORT
                    ).show()

                    else -> {}
                }
            }
        })
        alertDialog.create()
        alertDialog.show()

        if (runcode == 1) loadlocation(1, null)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.update_database -> {
                if (currentlocation in 1..3 && !sharedPreferences.getBoolean("Empty$currentlocation", true)) {
                    updateDatabaseForLocation(currentlocation)
                } else {
                    Toast.makeText(this, "Please add or select a location first.", Toast.LENGTH_SHORT).show()
                }
            }

            R.id.setting -> {
                val intent1 = Intent(
                    this,
                    SettingsActivity::class.java
                )
                startActivity(intent1)
            }

            R.id.contact -> {
                val intent2 = Intent(
                    this,
                    HTCenteres::class.java
                )
                startActivity(intent2)
            }

            R.id.privacy -> {
                openUrlSafely("https://homatherapy.org/privacy-policy/")
            }

            R.id.help -> {
                openUrlSafely("https://homatherapy.org/agnihotra-buddy-help/")
            }

            R.id.share -> try {
                val shareIntent = Intent(Intent.ACTION_SEND)
                shareIntent.setType("text/plain")
                shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Agnihotra Buddy")
                var shareMessage = "Give buddy a try .."

                shareMessage =
                    (shareMessage + "https://play.google.com/store/apps/details?id=" + "app.gahomatherapy.agnihotramitra").toString() + "\n\n"
                shareIntent.putExtra(Intent.EXTRA_TEXT, shareMessage)
                startActivity(Intent.createChooser(shareIntent, "choose one"))
            } catch (e: Exception) {
                //e.toString();
            }

            R.id.join -> {
                joinWhatsAppGroup()
            }

            R.id.about -> {
                val adb = AlertDialog.Builder(this, R.style.CustomAlertDialog)
                adb.setView(R.layout.dialogaboutus)
                adb.create().show()
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun joinWhatsAppGroup() {
        val groupInviteLink =
            "https://chat.whatsapp.com/Fhka1sX2krT3FFWFHuF1OU" // Replace with your invite link
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(groupInviteLink)
                setPackage("com.whatsapp") // Ensure the app is explicitly WhatsApp
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "WhatsApp is not installed! Redirecting to browser...",
                Toast.LENGTH_SHORT
            ).show()
            // Fallback: Open in browser if WhatsApp is not installed
            openUrlSafely(groupInviteLink)
        }
    }

    private fun loadlocation(loc: Int, datetoload: String?, checkExpiration: Boolean = true) {
        Log.d("loadlocationLoc", "loadlocation: $loc")
        var datetoload = datetoload
        if (!sharedPreferences!!.getBoolean("Empty$loc", true)) {

            currentlocation = loc

            val tv1 = binding.textViewLocation
            val tv2 = binding.textViewSunrise
            val tv5 = binding.textViewTZ
            tv2.visibility = View.VISIBLE
            val tv3 = binding.textViewSunset
            val tv4 = binding.textViewdate
            tv3.visibility = View.VISIBLE
            tv5.visibility = View.VISIBLE
            binding.settingIcon!!.visibility = View.VISIBLE
            if (!SHOWING_FUTURE_DATE) {
                binding.textViewTime.visibility = View.VISIBLE
            }
            val lo: Double
            val lt: Double
            when (loc) {
                1 -> {
                    Log.d(
                        "loadlocation1", "loadlocation: ${
                            sharedPreferences!!.getString(
                                "Location1",
                                getString(R.string.message_location_not)
                            )
                        }"
                    )
                    tv1.text = sharedPreferences!!.getString(
                        "Location1",
                        getString(R.string.message_location_not)
                    )
                    lo = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Longitude1",
                            0
                        )
                    )
                    lt = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Latitude1",
                            0
                        )
                    )
                    tv5.text =
                        "(" + String.format("%.4f", lo) + "," + String.format(
                            "%.4f",
                            lt
                        ) + ") " + sharedPreferences!!.getString("Timezone1", " TimeZone Not Set ")
                    if (checkExpiration) checkDatabaseExpiration(1)
                }

                2 -> {
                    Log.d(
                        "loadlocation2", "loadlocation: ${
                            sharedPreferences!!.getString(
                                "Location2",
                                getString(R.string.message_location_not)
                            )
                        }"
                    )
                    tv1.text = sharedPreferences!!.getString(
                        "Location2",
                        getString(R.string.message_location_not)
                    )
                    lo = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Longitude2",
                            0
                        )
                    )
                    lt = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Latitude2",
                            0
                        )
                    )
                    tv5.text = "(" + String.format("%.4f", lo) + "," + String.format(
                        "%.4f",
                        lt
                    ) + ") " + sharedPreferences!!.getString("Timezone2", " TimeZone Not Set ")
                    if (checkExpiration) checkDatabaseExpiration(2)
                }

                3 -> {
                    Log.d(
                        "loadlocation3", "loadlocation: ${
                            sharedPreferences!!.getString(
                                "Location3",
                                getString(R.string.message_location_not)
                            )
                        }"
                    )
                    tv1.text = sharedPreferences!!.getString(
                        "Location3",
                        getString(R.string.message_location_not)
                    )
                    lo = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Longitude3",
                            0
                        )
                    )
                    lt = java.lang.Double.longBitsToDouble(
                        sharedPreferences!!.getLong(
                            "Latitude3",
                            0
                        )
                    )
                    tv5.text = "(" + String.format("%.4f", lo) + "," + String.format(
                        "%.4f",
                        lt
                    ) + ") " + sharedPreferences!!.getString("Timezone3", " TimeZone Not Set ")
                    if (checkExpiration) checkDatabaseExpiration(3)
                }

                else -> {
                    tv1.text = sharedPreferences!!.getString(
                        "Location1",
                        getString(R.string.message_location_not)
                    )
                    tv5.text = sharedPreferences!!.getString("Timezone1", " TimeZone Not Set ")
                }
            }
            val dBhelper = DBhelper(this, loc)
            val locationZone = getLocationZoneId(loc)
            val todayLocal = LocalDate.now(locationZone)
            val dbFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)
            val displayFormatter = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.ENGLISH)

            val date1 = todayLocal.format(dbFormatter)
            if (datetoload == null) {
                datetoload = date1
                loadedDateStr = date1
                tv4.text = todayLocal.format(displayFormatter)
            }

            // Use lifecycleScope so this coroutine is auto-cancelled if the Activity is destroyed
            // (e.g. screen rotation, back press). Unscoped CoroutineScope() would continue running
            // and crash when it tries to update destroyed Views.
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Log.d("loadlocation: ", "loadlocation: $datetoload")
                    val entrydate: Entrydate? =
                        dBhelper.getDate(datetoload!!) // Suspend function call

                    withContext(Dispatchers.Main) {
                        if (isFinishing || isDestroyed) return@withContext
                        if (entrydate != null) {
                            tv2.visibility = View.VISIBLE
                            tv3.visibility = View.VISIBLE
                            CurrentSunrise = entrydate.sunrise
                            CurrentSunset = entrydate.sunset
                            formatSunriseSunsetViews()
                        } else {
                            tv2.text = "--:--:--"
                            tv3.text = "--:--:--"
                            CurrentSunrise = null
                            CurrentSunset = null
                        }

                        if (!SHOWING_FUTURE_DATE && sharedPreferences.getBoolean("countdown", false)) {
                            timecountdown?.cancel()
                            timecountdown = null
                            countdown()
                        }
                    }
                } catch (e: Exception) {
                    Log.e("loadlocation", "Error loading location date: ${e.message}", e)
                }
            }

        }
    }

    private fun getLocationZoneId(loc: Int): ZoneId {
        if (loc !in 1..3) return ZoneId.systemDefault()
        val tzId = sharedPreferences.getString("TimezoneId$loc", null)
        return try {
            if (!tzId.isNullOrBlank()) ZoneId.of(tzId) else ZoneId.systemDefault()
        } catch (e: Exception) {
            ZoneId.systemDefault()
        }
    }

    private fun shouldUse24HourFormat(): Boolean {
        val lang = Locale.getDefault().language
        return sharedPreferences.getBoolean("hours24", false) || lang == "de" || lang == "es"
    }

    private fun formatSunriseSunsetViews() {
        val risetime = CurrentSunrise
        val settime = CurrentSunset
        val use24h = shouldUse24HourFormat()
        simpleDateFormat1 = if (use24h) {
            SimpleDateFormat("HH:mm:ss", Locale.US)
        } else {
            SimpleDateFormat("hh:mm:ss a", Locale.US)
        }

        if (risetime.isNullOrEmpty() || settime.isNullOrEmpty()) return

        val tv2 = binding.textViewSunrise
        val tv3 = binding.textViewSunset
        tv2.visibility = View.VISIBLE
        tv3.visibility = View.VISIBLE

        try {
            val riseTimeParsed = LocalTime.parse(risetime)
            val setTimeParsed = LocalTime.parse(settime)
            if (use24h) {
                val fmt24 = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
                tv2.text = riseTimeParsed.format(fmt24)
                tv3.text = setTimeParsed.format(fmt24)
            } else {
                val fmt12 = DateTimeFormatter.ofPattern("hh:mm:ss", Locale.US)
                tv2.text = riseTimeParsed.format(fmt12) + getString(R.string.title_am)
                val setSuffix = if (setTimeParsed.hour >= 12) getString(R.string.title_pm) else getString(R.string.title_am)
                tv3.text = setTimeParsed.format(fmt12) + setSuffix
            }
        } catch (e: Exception) {
            Log.w("MainActivity", "Error formatting sunrise/sunset times: ${e.message}")
            tv2.text = risetime
            tv3.text = settime
        }
    }

    private fun checkDatabaseExpiration(loc: Int) {
        if (loc !in 1..3 || sharedPreferences.getBoolean("Empty$loc", true)) return
        val lastShown = sharedPreferences.getLong("last_expiring_dialog_$loc", 0L)
        if (System.currentTimeMillis() - lastShown < 24 * 60 * 60 * 1000L) {
            return
        }
        val locationZone = getLocationZoneId(loc)
        val todayLocal = LocalDate.now(locationZone)
        val dbFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)
        val datePlus7 = todayLocal.plusDays(7).format(dbFormatter)
        val todayStr = todayLocal.format(dbFormatter)

        val dBhelper = DBhelper(this, loc)
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val todayEntry = dBhelper.getDate(todayStr)
                val futureEntry = dBhelper.getDate(datePlus7)

                // If today's timings are missing (already expired) OR timings 7 days ahead are missing (expiring soon)
                if (todayEntry == null || futureEntry == null) {
                    val isMissingToday = (todayEntry == null)
                    withContext(Dispatchers.Main) {
                        if (!isFinishing && !isDestroyed) {
                            sharedPreferences.edit().putLong("last_expiring_dialog_$loc", System.currentTimeMillis()).apply()
                            showDatabaseExpirationDialog(loc, isMissingToday)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("ExpirationCheck", "Error checking database expiration: ${e.message}", e)
            }
        }
    }

    private fun showDatabaseExpirationDialog(loc: Int, isMissingToday: Boolean = false) {
        val builder = AlertDialog.Builder(this, R.style.CustomAlertDialog)
        builder.setTitle(R.string.title_database_expiring)
        builder.setMessage(
            if (isMissingToday) R.string.message_timings_missing_today
            else R.string.message_database_expiring
        )
        builder.setPositiveButton(R.string.title_update_now) { _, _ ->
            updateDatabaseForLocation(loc)
        }
        builder.setNeutralButton(R.string.title_change_location) { _, _ ->
            runforlocation(loc)
        }
        builder.setNegativeButton(R.string.title_remind_later, null)
        builder.create().show()
    }

    private fun updateDatabaseForLocation(loc: Int) {
        val latRaw = sharedPreferences.getLong("Latitude$loc", 0)
        val lonRaw = sharedPreferences.getLong("Longitude$loc", 0)
        if (latRaw == 0L && lonRaw == 0L) {
            runforlocation(loc)
            return
        }

        val lat = java.lang.Double.longBitsToDouble(latRaw)
        val longi = java.lang.Double.longBitsToDouble(lonRaw)
        val address = sharedPreferences.getString("Location$loc", "") ?: ""
        val tzname = sharedPreferences.getString("Timezone$loc", null)
            ?: TimeZone.getDefault().getDisplayName(false, TimeZone.LONG, Locale.ENGLISH)
        val tzId = sharedPreferences.getString("TimezoneId$loc", null)
            ?: tz
            ?: TimeZone.getDefault().id
        val dateStrings = generate300DayDateStrings(resolveZoneId(tzId))

        if (BuildConfig.ENABLE_LOCAL_TIMING_GENERATION) {
            val options = arrayOf<CharSequence>(
                getString(R.string.title_generate_locally),
                getString(R.string.title_download_homatherapie)
            )
            AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.title_choose_timing_source)
                .setItems(options) { _, which ->
                    if (which == 0) {
                        useLocalTimingGeneration = true
                        executeLocalTimingsGeneration(loc, lat, longi, address, tzId, tzname)
                    } else {
                        if (!isNetworkAvailable) {
                            Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
                            return@setItems
                        }
                        useLocalTimingGeneration = false
                        executeTimingsDownload(loc, lat, longi, address, tzId, tzname, dateStrings)
                    }
                }
                .create()
                .show()
        } else {
            if (!isNetworkAvailable) {
                Toast.makeText(this, R.string.message_no_internet, Toast.LENGTH_SHORT).show()
                return
            }
            executeTimingsDownload(loc, lat, longi, address, tzId, tzname, dateStrings)
        }
    }

    private fun Showlocations() {
        val alertDialog = AlertDialog.Builder(this)
        val locationsname: MutableList<String?> = ArrayList()
        val slotActions = mutableListOf<Int>() // 1..3 for slot, -1 for Add, -2 for Delete All

        for (slot in 1..3) {
            if (!sharedPreferences.getBoolean("Empty$slot", true)) {
                locationsname.add(sharedPreferences.getString("Location$slot", getString(R.string.title_location_not)))
                slotActions.add(slot)
            }
        }

        val count = slotActions.size
        Log.d("Showlocations11 ", "Showlocations: $count")

        locationsname.add(resources.getString(R.string.title_add_location))
        slotActions.add(-1)
        if (count > 0) {
            locationsname.add(resources.getString(R.string.title_delete_all_locations))
            slotActions.add(-2)
        }
        Log.d("Showlocations", "Showlocations: $locationsname")

        val items = locationsname.toTypedArray<CharSequence?>()

        alertDialog.setItems(items) { _, which ->
            when (val action = slotActions.getOrNull(which)) {
                1, 2, 3 -> {
                    SHOWING_FUTURE_DATE = false
                    binding.textViewTime.visibility = View.VISIBLE
                    loadlocation(action, null)
                    currentlocation = action
                }
                -1 -> runforlocation(0)
                -2 -> {
                    val alertd = AlertDialog.Builder(this@MainActivity)
                    alertd.setMessage(resources.getString(R.string.message_delete_confirm))
                    alertd.setPositiveButton(resources.getString(R.string.title_proceed)) { _, _ -> deletealllocation() }
                    alertd.setNegativeButton(resources.getString(R.string.title_cancel)) { _, _ -> }
                    alertd.create().show()
                }
            }
        }
        alertDialog.create()
        alertDialog.show()
    }


    private fun deletealllocation() {
        lifecycleScope.launch(Dispatchers.IO) {
            val editor = sharedPreferences.edit()

            SetAlarm().setalarm(applicationContext, 0) {}

            editor.putInt("Location", 0)
            editor.putBoolean("Empty1", true)
            editor.putBoolean("Empty2", true)
            editor.putBoolean("Empty3", true)
            editor.putString("Location1", getString(R.string.title_location_not))
            editor.putString("Location2", getString(R.string.title_location_not))
            editor.putString("Location3", getString(R.string.title_location_not))
            editor.putString("Timezone1", getString(R.string.title_timezone_not))
            editor.putString("Timezone2", getString(R.string.title_timezone_not))
            editor.putString("Timezone3", getString(R.string.title_timezone_not))
            editor.remove("TimezoneId1")
            editor.remove("TimezoneId2")
            editor.remove("TimezoneId3")
            editor.remove("last_expiring_dialog_1")
            editor.remove("last_expiring_dialog_2")
            editor.remove("last_expiring_dialog_3")
            editor.putInt("homelocation", 0)
            editor.putInt("alarmtime", 0)
            editor.putBoolean("reminders", false)
            editor.putString("ReminderString", getString(R.string.message_alarm))

            // Save cleared location state synchronously without wiping app_version_code or user preferences
            editor.commit()

            // Clear all records from the database
            val dBhelper = DBhelper(this@MainActivity, -1)
            dBhelper.deleteAllRecords()

            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext

                currentlocation = 0
                SHOWING_FUTURE_DATE = false

                timecountdown?.cancel()
                timecountdown = null
                swahaCountdown?.cancel()
                swahaCountdown = null

                runnable?.let {
                    handler.removeCallbacks(it)
                    runnable = null
                }

                CurrentSunrise = null
                CurrentSunset = null

                binding.apply {
                    textViewLocation.setText(R.string.message_location_not)
                    textViewSunrise.visibility = View.INVISIBLE
                    textViewSunset.visibility = View.INVISIBLE
                    textViewTZ.visibility = View.INVISIBLE
                    settingIcon!!.visibility = View.INVISIBLE
                    textViewTime.visibility = View.VISIBLE
                    textViewTime.text = ""
                }

                Toast.makeText(
                    this@MainActivity,
                    resources.getString(R.string.title_done),
                    Toast.LENGTH_SHORT
                ).show()

                // Always restart real-time clock display after deleting all locations
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed(object : Runnable {
                    override fun run() {
                        runnable = this
                        timetv?.text = simpleDateFormat1.format(Calendar.getInstance().time)
                        handler.postDelayed(this, 1000)
                    }
                }, 1000)
            }
        }
    }


    private fun rendellocation() {
        val alertDialog1 = AlertDialog.Builder(this, R.style.CustomAlertDialog)

        val items = arrayOf<CharSequence>(
            getString(R.string.title_delete), getString(R.string.title_rename)
        )
        alertDialog1.setItems(items) { dialog, which ->
            when (which) {
                0 -> renameloc(3) // Mode 3 is to run delete logic
                1 -> renameloc(0) // Mode 0 is to run rename logic
                else -> {}
            }
        }
        alertDialog1.create()
        alertDialog1.show()
    }

    private fun renameloc(mode: Int) { // Rename and Delete individual location
// mode = 0 for rename and location ....and 1 for asking new name - uses same alert dialog for save in mode 1

        val editor = sharedPreferences.edit()
        val mode1 = mode
        if (currentlocation != 0) {
            val bt1: String
            val bt2: String

            val location = "Location$currentlocation"

            val inputname = EditText(this@MainActivity)

            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
            val alertDialog = AlertDialog.Builder(this)
            alertDialog.setTitle(R.string.message_new_name)
            alertDialog.setView(inputname)
            inputname.layoutParams = lp

            if (mode == 3) {
                val adb = AlertDialog.Builder(this@MainActivity)
                adb.setMessage(resources.getString(R.string.title_delete) + " ? ")
                adb.setPositiveButton(
                    R.string.title_yes
                ) { _, _ ->
                    val deletingSlot = currentlocation
                    lifecycleScope.launch(Dispatchers.IO) {
                        val dBhelper = DBhelper(this@MainActivity, deletingSlot)
                        dBhelper.deleteLocationRecord(deletingSlot) // delete record of this location...
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            val newCount = (sharedPreferences.getInt("Location", 0) - 1).coerceAtLeast(0)
                            editor.putString("Location$deletingSlot", getString(R.string.title_location_not))
                            editor.putInt("Location", newCount)
                            editor.putString("Timezone$deletingSlot", getString(R.string.title_timezone_not))
                            editor.remove("TimezoneId$deletingSlot")
                            editor.remove("last_expiring_dialog_$deletingSlot")
                            editor.putBoolean("Empty$deletingSlot", true)

                            if (sharedPreferences.getInt("homelocation", 0) == deletingSlot) {
                                editor.putInt("homelocation", 0)
                                val hadAlarm = sharedPreferences.getInt("alarmtime", 0) != 0 ||
                                    sharedPreferences.getBoolean("reminders", false)
                                if (hadAlarm) {
                                    SetAlarm().setalarm(applicationContext, 0) {}
                                    editor.putInt("alarmtime", 0)
                                    editor.putBoolean("reminders", false)
                                    editor.putString("ReminderString", getString(R.string.message_alarm))
                                    Toast.makeText(
                                        applicationContext,
                                        "Home Location Deleted, Notification disabled.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        applicationContext,
                                        "Home Location Deleted.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                            editor.apply()

                            timecountdown?.cancel()
                            timecountdown = null
                            CurrentSunrise = null
                            CurrentSunset = null
                            currentlocation = 0
                            sethomelocation()

                            binding.textViewTime.visibility = View.VISIBLE
                            binding.textViewSunrise.text = ""
                            binding.textViewSunset.text = ""
                            binding.textViewTZ.text = ""
                            binding.textViewLocation.text = getString(R.string.message_location_not)
                            binding.settingIcon!!.visibility = View.INVISIBLE

                            Toast.makeText(
                                this@MainActivity,
                                R.string.title_done,
                                Toast.LENGTH_SHORT
                            ).show()
                            Showlocations()
                        }
                    }
                }
                adb.setNegativeButton(
                    R.string.title_no
                ) { dialog, which -> }
                adb.create().show()
                return
            }


            if (mode == 0) {
                bt1 = getString(R.string.title_rename)
                bt2 = getString(R.string.title_cancel)
            } else {
                bt1 = getString(R.string.title_save)
                bt2 = getString(R.string.title_cancel)
            }
            alertDialog.setPositiveButton(
                bt1
            ) { dialog, which ->
                if (inputname.text.toString().length > 1) {
                    if (mode1 == 0) {
                        editor.putString(location, inputname.text.toString())
                        editor.commit()
                        val tv = findViewById<TextView>(R.id.textViewLocation)
                        tv.text = inputname.text.toString()
                    } else newname = inputname.text.toString()
                    Toast.makeText(applicationContext, R.string.title_done, Toast.LENGTH_SHORT)
                        .show()
                } else Toast.makeText(
                    this@MainActivity,
                    R.string.message_atleast2,
                    Toast.LENGTH_SHORT
                ).show()
            }
            alertDialog.setNegativeButton(
                bt2
            ) { dialog, which -> }
            alertDialog.create()
            alertDialog.show()
        }
        //if (newname != null);
    }

    private fun showdate() {
        val myCalendar = Calendar.getInstance()

        val sd = SimpleDateFormat("dd.MM.yyyy", Locale.US)
        val sd2 = SimpleDateFormat("dd MMMM yyyy", Locale.ENGLISH)

        var date2: String? = null
        lifecycleScope.launch(Dispatchers.IO) {
            val dbHelper = DBhelper(applicationContext, currentlocation)
            date2 = dbHelper.getLastDate()
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                val date =
                    OnDateSetListener { _, year, monthOfYear, dayOfMonth ->
                        if (isFinishing || isDestroyed) return@OnDateSetListener
                        myCalendar[Calendar.YEAR] = year
                        myCalendar[Calendar.MONTH] = monthOfYear
                        myCalendar[Calendar.DAY_OF_MONTH] = dayOfMonth
                        val selectedDate = LocalDate.of(year, monthOfYear + 1, dayOfMonth)
                        val todayLocal = LocalDate.now(getLocationZoneId(currentlocation))

                        if (selectedDate.isAfter(todayLocal)) {
                            SHOWING_FUTURE_DATE = true
                            loadlocation(currentlocation, sd.format(myCalendar.time))
                            binding.textViewdate.text = sd2.format(myCalendar.time)
                            timetv?.visibility = View.GONE
                            timecountdown?.cancel()
                            timecountdown = null
                            timetv?.text = ""
                        } else {
                            SHOWING_FUTURE_DATE = false
                            loadlocation(currentlocation, sd.format(myCalendar.time))
                            binding.textViewdate.text = sd2.format(myCalendar.time)
                            timetv?.visibility = View.VISIBLE
                            timecountdown?.cancel()
                            timecountdown = null
                            if (sharedPreferences.getBoolean("countdown", false)) {
                                countdown()
                            }
                        }
                    }
                val datePickerDialog = DatePickerDialog(
                    this@MainActivity, date,
                    myCalendar[Calendar.YEAR], myCalendar[Calendar.MONTH],
                    myCalendar[Calendar.DAY_OF_MONTH]
                )

                var date3: Date? = null
                try {
                    val d2 = date2
                    if (d2 != null) {
                        date3 = sd.parse(d2)
                    }
                } catch (_: Exception) {
                }
                if (date3 != null && date3.time > Calendar.getInstance().timeInMillis) {
                    datePickerDialog.datePicker.maxDate = date3.time
                    datePickerDialog.datePicker.minDate =
                        Calendar.getInstance().timeInMillis - 1000
                    datePickerDialog.show()
                }
            }
        }
    }


    private fun getAddress(lat: Double, lng: Double): String {
        var addr = getString(R.string.message_location_notfound)
        if (lat in -90.0..90.0 && lng in -180.0..180.0) {
            val geocoder = Geocoder(this@MainActivity, Locale.getDefault())
            try {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(lat, lng, 1)
                if (!addresses.isNullOrEmpty()) {
                    val obj = addresses[0]
                    addr = obj.getAddressLine(0) ?: addr
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }

            return addr
        } else return getString(R.string.message_location_notfound)
    }

    private fun sethomelocation() {
        val editor = sharedPreferences.edit()

        if (sharedPreferences.getInt("homelocation", 1) == 0) // Set home location if it is 0
        {  // Home location delete problem fixing...setting home location to next available location
            if (!sharedPreferences.getBoolean("Empty1", true)) {
                editor.putInt("homelocation", 1)
            } else if (!sharedPreferences.getBoolean("Empty2", true)) {
                editor.putInt("homelocation", 2)
            } else if (!sharedPreferences.getBoolean("Empty3", true)) {
                editor.putInt("homelocation", 3)
            } else {
                editor.putInt("homelocation", 0)
            }
        }
        editor.apply()
    }

}