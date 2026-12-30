package app.gahomatherapy.agnihotramitra.activity

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.gahomatherapy.agnihotramitra.R
import app.gahomatherapy.agnihotramitra.databinding.ActivityMapsBinding
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMap.OnMarkerDragListener
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.PlacesClient
import com.google.android.libraries.places.widget.PlaceAutocomplete
import com.google.android.libraries.places.widget.PlaceAutocompleteActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MapsActivity : FragmentActivity(), OnMapReadyCallback {
    private val MY_PERMISSIONS_REQUEST_LOCATION = 99
    private var mMap: GoogleMap? = null
    private var ilng: Double? = null
    private var ilats: Double? = null
    private var intentcall = false
    private var mCurrLocationMarker: Marker? = null
    private var mFusedLocationClient: FusedLocationProviderClient? = null
    private var activeLocationCallback: LocationCallback? = null
    private var placesClient: PlacesClient? = null
    private var fetchCancellationTokenSource: CancellationTokenSource? = null
    private var selectedPlaceName: String? = null
    private var hasSetInitialLocation = false
    private lateinit var binding: ActivityMapsBinding

    private val placeSearchLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            val prediction = PlaceAutocomplete.getPredictionFromIntent(data)
            val sessionToken = PlaceAutocomplete.getSessionTokenFromIntent(data)
            if (prediction != null) {
                selectedPlaceName = prediction.getPrimaryText(null)?.toString()?.takeIf { it.isNotBlank() }
                fetchPlaceCoordinates(prediction.placeId, sessionToken)
            } else {
                Toast.makeText(this, R.string.message_location_notfound, Toast.LENGTH_SHORT).show()
            }
        } else if (result.resultCode == PlaceAutocompleteActivity.RESULT_ERROR) {
            val status = PlaceAutocomplete.getResultStatusFromIntent(data)
            Toast.makeText(
                this,
                status?.statusMessage ?: getString(R.string.message_location_notfound),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMapsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mapLayout) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }

        mFusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as? SupportMapFragment
        mapFragment?.getMapAsync(this)

        if (!Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(applicationContext, "YOUR_GOOGLE_MAPS_API_KEY")
        }
        placesClient = Places.createClient(this)

        binding.placeAutocomplete.setOnClickListener {
            val searchIntent = PlaceAutocomplete.createIntent(this) {}
            placeSearchLauncher.launch(searchIntent)
        }

        val intent = intent
        if (intent != null && intent.getIntExtra("Source", 0) == 6) {
            ilats = intent.getDoubleExtra("Latitude", 78.0)
            ilng = intent.getDoubleExtra("Longitude", 23.0)
            intentcall = true
        }

        checkLocationPermission()
    }

    private fun fetchPlaceCoordinates(placeId: String, sessionToken: AutocompleteSessionToken?) {
        val client = placesClient ?: Places.createClient(this).also { placesClient = it }
        fetchCancellationTokenSource?.cancel()
        val cancelSource = CancellationTokenSource()
        fetchCancellationTokenSource = cancelSource

        // Request only LOCATION to stay in the lowest Essentials billing tier.
        val request = FetchPlaceRequest.builder(placeId, listOf(Place.Field.LOCATION))
            .setSessionToken(sessionToken)
            .setCancellationToken(cancelSource.token)
            .build()

        client.fetchPlace(request)
            .addOnSuccessListener { response ->
                if (isFinishing || isDestroyed) return@addOnSuccessListener
                val location = response.place.location
                if (location != null) {
                    hasSetInitialLocation = true
                    updatemap(location)
                } else {
                    Toast.makeText(this, R.string.message_location_notfound, Toast.LENGTH_SHORT).show()
                }
            }
            .addOnFailureListener {
                if (isFinishing || isDestroyed) return@addOnFailureListener
                Toast.makeText(this, R.string.message_location_notfound, Toast.LENGTH_SHORT).show()
            }
    }

    override fun onDestroy() {
        fetchCancellationTokenSource?.cancel()
        fetchCancellationTokenSource = null
        activeLocationCallback?.let { callback ->
            mFusedLocationClient?.removeLocationUpdates(callback)
        }
        activeLocationCallback = null
        super.onDestroy()
    }

    private fun updatemap(latLng: LatLng) {
        showLocationOnMap(latLng)
    }

    private fun showLocationOnMap(latLng: LatLng) {
        mCurrLocationMarker?.remove()
        val markerOptions = MarkerOptions().apply {
            position(latLng)
            title("Agnihotra Location")
            icon(BitmapDescriptorFactory.fromResource(R.drawable.location1))
            draggable(true)
        }
        mCurrLocationMarker = mMap?.addMarker(markerOptions)
        mMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 18f))
        updateLocationAndFetchAddress(latLng.latitude, latLng.longitude)
    }

    private fun updateLocationAndFetchAddress(lat: Double, lng: Double) {
        binding.textViewlongi.text = lng.toString()
        binding.textViewLatti.text = lat.toString()

        if (lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            binding.textViewnamelocation.text = getString(R.string.message_location_notfound)
            return
        }

        val geocoder = Geocoder(this@MapsActivity, Locale.getDefault())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<android.location.Address>) {
                        val fallbackName = selectedPlaceName ?: getString(R.string.message_location_notfound)
                        val addr = addresses.firstOrNull()?.getAddressLine(0) ?: fallbackName
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                binding.textViewnamelocation.text = addr
                            }
                        }
                    }

                    override fun onError(errorMessage: String?) {
                        val fallbackName = selectedPlaceName ?: getString(R.string.message_location_notfound)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                binding.textViewnamelocation.text = fallbackName
                            }
                        }
                    }
                })
            } catch (e: Exception) {
                binding.textViewnamelocation.text = selectedPlaceName ?: getString(R.string.message_location_notfound)
            }
        } else {
            lifecycleScope.launch(Dispatchers.IO) {
                val fallbackName = selectedPlaceName ?: getString(R.string.message_location_notfound)
                val addr = try {
                    @Suppress("DEPRECATION")
                    val addresses = geocoder.getFromLocation(lat, lng, 1)
                    addresses?.firstOrNull()?.getAddressLine(0) ?: fallbackName
                } catch (e: Exception) {
                    fallbackName
                }
                withContext(Dispatchers.Main) {
                    if (!isFinishing && !isDestroyed) {
                        binding.textViewnamelocation.text = addr
                    }
                }
            }
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap?.mapType = GoogleMap.MAP_TYPE_HYBRID

        binding.buttontogglesat.setOnClickListener {
            mMap?.let { map ->
                if (map.mapType == GoogleMap.MAP_TYPE_HYBRID) {
                    binding.buttontogglesat.setText(R.string.title_satellite)
                    map.mapType = GoogleMap.MAP_TYPE_NORMAL
                } else {
                    map.mapType = GoogleMap.MAP_TYPE_HYBRID
                    binding.buttontogglesat.setText(R.string.title_mapv)
                }
            }
        }

        binding.button2map.setOnClickListener {
            var longi1 = 230.0
            var lati1 = 230.0

            try {
                longi1 = binding.textViewlongi.text.toString().toDouble()
                lati1 = binding.textViewLatti.text.toString().toDouble()
            } catch (e: NumberFormatException) {
            }

            val intent = Intent(this@MapsActivity, MainActivity::class.java)
            if (longi1 > -180 && longi1 < 180 && lati1 > -90 && lati1 < 90) {
                intent.putExtra("Longitude", longi1)
                intent.putExtra("Latitude", lati1)
                intent.putExtra("requestCode", 420)
                intent.putExtra("LocationName", binding.textViewnamelocation.text.toString())
                setResult(1, intent)
                finish()
            } else {
                Toast.makeText(this@MapsActivity, R.string.title_invalid_value, Toast.LENGTH_SHORT)
                    .show()
            }
        }

        if (intentcall && ilats != null && ilng != null) {
            showLocationOnMap(LatLng(ilats!!, ilng!!))
        }

        mMap?.setOnMapClickListener { latLng ->
            hasSetInitialLocation = true
            selectedPlaceName = null
            showLocationOnMap(latLng)
        }

        mMap?.setOnMarkerDragListener(object : OnMarkerDragListener {
            override fun onMarkerDragStart(marker: Marker) {}

            override fun onMarkerDrag(marker: Marker) {
                val lng = marker.position.longitude
                val lat = marker.position.latitude
                binding.textViewlongi.text = lng.toString()
                binding.textViewLatti.text = lat.toString()
            }

            override fun onMarkerDragEnd(marker: Marker) {
                hasSetInitialLocation = true
                selectedPlaceName = null
                val lng = marker.position.longitude
                val lat = marker.position.latitude
                updateLocationAndFetchAddress(lat, lng)
            }
        })

        if (hasLocationPermission()) {
            enableMyLocationAndFetch()
        } else {
            checkLocationPermission()
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun enableMyLocationAndFetch() {
        if (!hasLocationPermission()) return
        try {
            mMap?.isMyLocationEnabled = true
        } catch (e: SecurityException) {
            // Permission might be revoked
        }

        if (intentcall) return

        val fusedClient = mFusedLocationClient ?: return

        // 1. Instant fetch from cached location (< 50ms)
        fusedClient.lastLocation.addOnSuccessListener { location ->
            if (!isFinishing && !isDestroyed && location != null && !hasSetInitialLocation && !intentcall) {
                hasSetInitialLocation = true
                showLocationOnMap(LatLng(location.latitude, location.longitude))
            }
        }

        // 2. Fast fresh location update (never overwrites a user search or map tap)
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000)
            .setMinUpdateIntervalMillis(1000)
            .setMaxUpdates(1)
            .build()

        activeLocationCallback?.let { fusedClient.removeLocationUpdates(it) }
        val locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                fusedClient.removeLocationUpdates(this)
                if (activeLocationCallback === this) activeLocationCallback = null
                val location = locationResult.lastLocation ?: return
                if (!isFinishing && !isDestroyed && !intentcall && !hasSetInitialLocation) {
                    hasSetInitialLocation = true
                    showLocationOnMap(LatLng(location.latitude, location.longitude))
                }
            }
        }
        activeLocationCallback = locationCallback

        try {
            fusedClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            // Handled
        }
    }

    private fun checkLocationPermission() {
        if (!hasLocationPermission()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                MY_PERMISSIONS_REQUEST_LOCATION
            )
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == MY_PERMISSIONS_REQUEST_LOCATION) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                enableMyLocationAndFetch()
            }
        }
    }
}
