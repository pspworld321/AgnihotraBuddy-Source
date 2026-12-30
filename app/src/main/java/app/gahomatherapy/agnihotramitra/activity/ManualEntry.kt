package app.gahomatherapy.agnihotramitra.activity

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.preference.PreferenceManager
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.ActivityManualEntryBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ManualEntry : AppCompatActivity() {
    private lateinit var sharedPreferences: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor
    private val TOOLTIP_SHOWN_KEY = "tooltip_shown"

    private lateinit var binding: ActivityManualEntryBinding
    private lateinit var mFusedLocationClient: FusedLocationProviderClient
    private var activeLocationCallback: LocationCallback? = null

    private val LOCATION_PERMISSION_REQUEST_CODE = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityManualEntryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        mFusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        // Button to see the location on the map
        binding.buttonseeonmap.setOnClickListener {
            handleMapButtonClick()
        }

        // Button to manually enter the location and finish
        binding.buttonmanual.setOnClickListener {
            handleManualButtonClick()
        }

        // Button to find the current location
        binding.buttonfindlocation.setOnClickListener {
            checkLocationPermission()
        }

        /* binding.buttonfindlocation.post {
            showTooltipBelow(binding.buttonfindlocation, "Tap here to find your location")
        }*/

        sharedPreferences = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        editor = sharedPreferences.edit()
        // Show tooltip only the first time the UI opens
        if (!sharedPreferences.getBoolean(TOOLTIP_SHOWN_KEY, false)) {
            lifecycleScope.launch {
                delay(1000)
                if (isFinishing || isDestroyed) return@launch
                binding.buttonfindlocation.post {
                    if (!isFinishing && !isDestroyed && binding.buttonfindlocation.isAttachedToWindow) {
                        showTooltipBelow(binding.buttonfindlocation)
                    }
                }
            }

            editor.putBoolean(TOOLTIP_SHOWN_KEY, true).apply()
        }
    }


    private fun showTooltipBelow(anchorView: View) {
        val tooltipView = LayoutInflater.from(anchorView.context)
            .inflate(R.layout.tooltip_layout, null)

        val tooltipText = tooltipView.findViewById<TextView>(R.id.tooltip_text)
        tooltipText.text = getString(R.string.find_location)

        val popupWindow = PopupWindow(
            tooltipView,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        /// Measure the tooltip width to calculate the offset for horizontal centering
        tooltipView.measure(
            View.MeasureSpec.UNSPECIFIED,
            View.MeasureSpec.UNSPECIFIED
        )
        val tooltipWidth = tooltipView.measuredWidth
        val anchorWidth = anchorView.width

        val horizontalOffset = (anchorWidth - tooltipWidth) / 2

        // Show tooltip below the ImageButton with horizontal centering and a slight vertical offset
        try {
            if (!isFinishing && !isDestroyed && anchorView.isAttachedToWindow) {
                popupWindow.showAsDropDown(anchorView, horizontalOffset, 0)
            }
        } catch (e: Exception) {
            return
        }

        // Dismiss the tooltip safely after 3 seconds
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (!isFinishing && !isDestroyed && popupWindow.isShowing) {
                    popupWindow.dismiss()
                }
            } catch (e: Exception) {
                // Ignore if already detached
            }
        }, 3000)
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkLocationPermission() {
        if (!hasLocationPermission()) {
            // Request location permission (supports both Precise and Approximate on Android 12+)
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                LOCATION_PERMISSION_REQUEST_CODE
            )
        } else {
            // Permission already granted
            handleFindLocationButtonClick()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                handleFindLocationButtonClick()
            } else {
                showToast(R.string.message_permission_required)
            }
        }
    }


    private fun handleMapButtonClick() {
        val latInput = binding.editTextLat.text.toString().trim().replace(',', '.')
        val longInput = binding.EditTextLong.text.toString().trim().replace(',', '.')

        try {
            val latitude = latInput.toDouble()
            val longitude = longInput.toDouble()

            if (latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                val intent = Intent(this, MapsActivity::class.java).apply {
                    putExtra("Latitude", latitude)
                    putExtra("Longitude", longitude)
                    putExtra("Source", 6)
                }
                startActivityForResult(intent, 111)
            } else {
                showToast(R.string.title_invalid_value)
            }
        } catch (e: NumberFormatException) {
            showToast(R.string.title_invalid_value)
        }
    }

    private fun handleManualButtonClick() {
        val latInput = binding.editTextLat.text.toString().trim().replace(',', '.')
        val longInput = binding.EditTextLong.text.toString().trim().replace(',', '.')

        try {
            val latitude = latInput.toDouble()
            val longitude = longInput.toDouble()

            if (latitude in -90.0..90.0 && longitude in -180.0..180.0) {
                val intent = Intent().apply {
                    putExtra("Latitude", latitude)
                    putExtra("Longitude", longitude)
                }
                setResult(210, intent)
                finish()
            } else {
                showToast(R.string.title_invalid_value)
            }
        } catch (e: NumberFormatException) {
            showToast(R.string.title_invalid_value)
        }
    }

    private fun handleFindLocationButtonClick() {
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager

        if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            showToast(R.string.message_no_gps)
        } else if (hasLocationPermission()) {
            try {
                mFusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                    if (location != null) {
                        updateLocation(location)
                    } else {
                        requestFreshLocationFallback()
                    }
                }.addOnFailureListener {
                    if (!isFinishing && !isDestroyed) requestFreshLocationFallback()
                }
            } catch (e: SecurityException) {
                showToast(R.string.message_permission_required)
            }
        } else {
            showToast(R.string.message_permission_required)
        }
    }

    private fun requestFreshLocationFallback() {
        if (!hasLocationPermission()) return
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000)
            .setMinUpdateIntervalMillis(1000)
            .setMaxUpdates(1)
            .build()

        activeLocationCallback?.let { mFusedLocationClient.removeLocationUpdates(it) }
        val callback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                mFusedLocationClient.removeLocationUpdates(this)
                if (activeLocationCallback === this) activeLocationCallback = null
                if (isFinishing || isDestroyed) return
                val location = locationResult.lastLocation
                if (location != null) {
                    updateLocation(location)
                } else {
                    showToast(R.string.message_error)
                }
            }
        }
        activeLocationCallback = callback
        try {
            mFusedLocationClient.requestLocationUpdates(locationRequest, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            showToast(R.string.message_permission_required)
        }
    }

    override fun onDestroy() {
        activeLocationCallback?.let { mFusedLocationClient.removeLocationUpdates(it) }
        activeLocationCallback = null
        super.onDestroy()
    }

    private fun updateLocation(location: Location) {
        binding.editTextLat.setText(location.latitude.toString())
        binding.EditTextLong.setText(location.longitude.toString())
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 111 && data != null) {
            val latitude = data.getDoubleExtra("Latitude", 23.0)
            val longitude = data.getDoubleExtra("Longitude", 78.0)
            val locationName = data.getStringExtra("LocationName")

            val resultIntent = Intent().apply {
                putExtra("Latitude", latitude)
                putExtra("Longitude", longitude)
                putExtra("requestCode", 420)
                putExtra("LocationName", locationName)
            }
            setResult(1, resultIntent)
            finish()
        }
    }

    private fun showToast(messageResId: Int) {
        Toast.makeText(this, messageResId, Toast.LENGTH_SHORT).show()
    }
}
