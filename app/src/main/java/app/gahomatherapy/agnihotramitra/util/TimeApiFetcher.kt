package app.gahomatherapy.agnihotramitra.util

import android.app.Activity
import android.app.ProgressDialog
import android.content.Context
import android.os.AsyncTask
import android.util.Log
import app.gahomatherapy.agnihotramitra.BuildConfig
import app.gahomatherapy.agnihotramitra.R
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

// Callback interface to return response to SettingActivity
interface TimeApiCallback {
    fun onTimeApiResponse(timezone: String, datetime: String)
    fun onTimeApiError(errorMessage: String)
}

class TimeApiFetcher(
    private val context: Context,
    private val progressDialog: ProgressDialog,
    private val callback: TimeApiCallback
) : AsyncTask<Void, Void, String?>() {

    override fun doInBackground(vararg params: Void?): String? {
        // High reliability atomic UTC via HTTP Date header (instant < 200ms, works great on slow networks)
        val headerTime = fetchTimeFromHttpHeader("https://clients3.google.com/generate_204")
            ?: fetchTimeFromHttpHeader("https://www.google.com")
        if (headerTime != null) return headerTime

        // Fast, reliable HTTPS time service
        val primaryUrl = "https://timeapi.io/api/time/current/zone?timeZone=UTC"
        val response = fetchFromUrl(primaryUrl)
        if (response != null) return response

        // Fallback endpoint if primary is unreachable
        val fallbackUrl = "https://worldtimeapi.org/api/timezone/Etc/UTC"
        return fetchFromUrl(fallbackUrl)
    }

    private fun fetchTimeFromHttpHeader(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 5000
                readTimeout = 5000
                useCaches = false
                setRequestProperty("User-Agent", "AgnihotraBuddy/${BuildConfig.VERSION_NAME}")
                connect()
            }

            val serverDateMillis = connection.date

            if (serverDateMillis > 0) {
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val formattedUtc = sdf.format(Date(serverDateMillis))

                val json = JSONObject()
                json.put("dateTime", formattedUtc)
                json.put("timeZone", "UTC")
                json.toString()
            } else {
                null
            }
        } catch (e: Exception) {
            Log.w("HTTP_TIME_ERROR", "Failed to fetch time from $urlString header: ${e.message}")
            null
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun fetchFromUrl(urlString: String): String? {
        var urlConnection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            urlConnection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000  // 6 second connect timeout for slow connections
                readTimeout = 6000     // 6 second read timeout for slow connections
                setRequestProperty("User-Agent", "AgnihotraBuddy/${BuildConfig.VERSION_NAME}")
            }

            val responseCode = urlConnection.responseCode
            if (responseCode == HttpURLConnection.HTTP_OK) {
                BufferedReader(InputStreamReader(urlConnection.inputStream)).use { it.readText() }
            } else {
                null
            }
        } catch (e: SocketTimeoutException) {
            Log.w("TIMEOUT_ERROR", "API call timed out for $urlString: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w("ERROR", "Failed to fetch time from $urlString: ${e.message}")
            null
        } finally {
            try {
                urlConnection?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    override fun onPostExecute(response: String?) {
        val activity = context as? Activity
        try {
            if (activity == null || (!activity.isFinishing && !activity.isDestroyed)) {
                if (progressDialog.isShowing) {
                    progressDialog.dismiss()
                }
            }
        } catch (e: Exception) {
            Log.w("TimeApiFetcher", "Error dismissing dialog: ${e.message}")
        }

        if (activity != null && (activity.isFinishing || activity.isDestroyed)) {
            return
        }

        if (response == null) {
            callback.onTimeApiError(context.getString(R.string.unable_to_fetch_time))
            return
        }

        try {
            Log.d("API_RESPONSE", response)

            val jsonObject = JSONObject(response)

            // Supports both timeapi.io ("dateTime") and worldtimeapi ("datetime" / "currentDateTime")
            val dateTime = when {
                jsonObject.has("dateTime") -> jsonObject.getString("dateTime")
                jsonObject.has("datetime") -> jsonObject.getString("datetime")
                jsonObject.has("currentDateTime") -> jsonObject.getString("currentDateTime")
                else -> throw IllegalArgumentException("No recognized date/time field in response")
            }

            val timezone = when {
                jsonObject.has("timeZone") -> jsonObject.optString("timeZone", "UTC")
                jsonObject.has("timezone") -> jsonObject.optString("timezone", "UTC")
                jsonObject.has("timeZoneName") -> jsonObject.optString("timeZoneName", "UTC")
                else -> "UTC"
            }

            callback.onTimeApiResponse(timezone, dateTime)

        } catch (e: Exception) {
            Log.e("JSON_ERROR", "Error parsing response: ${e.message}", e)
            callback.onTimeApiError("Error parsing time data.")
        }
    }

    override fun onPreExecute() {
        try {
            progressDialog.setProgressStyle(ProgressDialog.STYLE_SPINNER)
            progressDialog.setMessage("Checking internet time...")
            progressDialog.isIndeterminate = true
            progressDialog.setCancelable(true) // User can cancel anytime, never freezes the screen
            progressDialog.show()
        } catch (e: Exception) {
            Log.w("TimeApiFetcher", "Error showing dialog: ${e.message}")
        }
    }
}