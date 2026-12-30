package app.gahomatherapy.agnihotramitra.util

import android.app.Activity
import android.app.ProgressDialog
import android.content.Context
import android.util.Log
import android.widget.Toast
import app.gahomatherapy.agnihotramitra.BuildConfig
import app.gahomatherapy.agnihotramitra.db.DBhelper
import app.gahomatherapy.agnihotramitra.model.Entrydate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

class QuerytoAPI(
    private val mcontext: Context,
    private val locationnum: Int,
    private val progressDialog: ProgressDialog? = null
) {
    companion object {
        private const val TAG = "QuerytoAPI"
        private const val API_URL = "https://www.homatherapie.de/en/Agnihotra_Zeitenprogramm/results/api/v2"
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_CONCURRENT_REQUESTS = 2

        data class DownloadValidation(
            val isValid: Boolean,
            val uniqueEntries: List<Entrydate>,
            val missingRequiredDates: Set<String>
        )

        /**
         * Verifies that all download chunks succeeded and all required dates (e.g. today & today+7)
         * are present before committing records to Room DB.
         */
        fun validateDownload(
            entries: List<Entrydate>,
            totalChunks: Int,
            networkFailedChunks: Int,
            requiredDates: Set<String>
        ): DownloadValidation {
            val uniqueEntries = entries.distinctBy { it.date }
            val presentDates = uniqueEntries.mapTo(HashSet(uniqueEntries.size)) { it.date }
            val missing = requiredDates.filterNotTo(LinkedHashSet()) { it in presentDates }
            val isValid = totalChunks > 0 &&
                networkFailedChunks == 0 &&
                uniqueEntries.isNotEmpty() &&
                missing.isEmpty()
            return DownloadValidation(
                isValid = isValid,
                uniqueEntries = uniqueEntries,
                missingRequiredDates = missing
            )
        }

        /**
         * Safely downloads timing chunks with throttled concurrency, performs one sequential
         * recovery pass for failed chunks, validates completeness and required dates,
         * atomically replaces the location's DB records, and guarantees progress dialog dismissal.
         */
        fun downloadAllChunks(
            context: Context,
            locationNum: Int,
            progressDialog: ProgressDialog? = null,
            queryStrings: List<String>,
            dialogMessage: String = "Downloading timings, please wait...",
            requiredDates: Set<String> = emptySet(),
            onComplete: (success: Boolean, totalAdded: Int) -> Unit
        ) {
            val scopeJob = Job()
            val scope = CoroutineScope(Dispatchers.Main + scopeJob)

            scope.launch {
                val dialog = progressDialog ?: ProgressDialog(context)
                try {
                    dialog.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
                    dialog.setMessage(dialogMessage)
                    dialog.isIndeterminate = false
                    dialog.max = 100
                    dialog.progress = 0
                    dialog.setCancelable(true)
                    dialog.setOnCancelListener {
                        Log.i(TAG, "Download cancelled by user")
                        scopeJob.cancel()
                    }
                    if (context is Activity && !context.isFinishing && !context.isDestroyed) {
                        dialog.show()
                        dialog.progress = 0
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not show ProgressDialog: ${e.message}")
                }

                val dbHelper = DBhelper(context, locationNum)
                var totalAdded = 0
                val totalChunks = queryStrings.size
                var hasServerResponse = false
                var hasInvalidTimings = false
                var networkFailedChunks = 0
                var hasMissingRequiredDates = false
                var userCancelled = false

                try {
                    val allEntries = mutableListOf<Entrydate>()
                    val completedCount = AtomicInteger(0)
                    val semaphore = Semaphore(MAX_CONCURRENT_REQUESTS)

                    withContext(Dispatchers.IO) {
                        if (totalChunks == 0) return@withContext

                        suspend fun updateProgress(percent: Int) {
                            withContext(Dispatchers.Main) {
                                try {
                                    if (context is Activity && !context.isFinishing && !context.isDestroyed && dialog.isShowing) {
                                        dialog.progress = percent
                                        dialog.setMessage("$dialogMessage $percent%")
                                    }
                                } catch (e: Exception) {
                                    Log.w(TAG, "Error updating progress: ${e.message}")
                                }
                            }
                        }

                        fun isJsonObjectResponse(resp: String?): Boolean {
                            return !resp.isNullOrEmpty() && resp.trimStart().startsWith("{")
                        }

                        val deferredDownloads = queryStrings.map { query ->
                            async {
                                semaphore.withPermit {
                                    var response = postRequest(query)
                                    var retries = 0
                                    while (!isJsonObjectResponse(response) && retries < 2) {
                                        retries++
                                        delay(800L * retries)
                                        response = postRequest(query)
                                    }

                                    val completed = completedCount.incrementAndGet()
                                    val percent = ((completed * 100) / totalChunks).coerceIn(0, 100)
                                    updateProgress(percent)

                                    query to response
                                }
                            }
                        }

                        val initialResults = deferredDownloads.awaitAll().toMutableList()

                        // One sequential recovery pass for any chunk that still failed or returned non-JSON
                        val failedIndices = initialResults.indices.filter { !isJsonObjectResponse(initialResults[it].second) }
                        if (failedIndices.isNotEmpty()) {
                            Log.w(TAG, "Retrying ${failedIndices.size} failed chunk(s) sequentially")
                            for (idx in failedIndices) {
                                delay(1000L)
                                val query = initialResults[idx].first
                                val retryResp = postRequest(query)
                                initialResults[idx] = query to retryResp
                            }
                        }

                        for ((_, response) in initialResults) {
                            if (isJsonObjectResponse(response)) {
                                hasServerResponse = true
                                val parseResult = parseTimingsResult(response!!, locationNum)
                                if (parseResult.invalidTimingsDetected) {
                                    hasInvalidTimings = true
                                }
                                if (parseResult.entries.isNotEmpty()) {
                                    allEntries.addAll(parseResult.entries)
                                }
                            } else {
                                networkFailedChunks++
                            }
                        }

                        val validation = validateDownload(
                            entries = allEntries,
                            totalChunks = totalChunks,
                            networkFailedChunks = networkFailedChunks,
                            requiredDates = requiredDates
                        )
                        hasMissingRequiredDates = validation.missingRequiredDates.isNotEmpty()

                        if (validation.isValid) {
                            val insertResult = dbHelper.replaceLocationDates(validation.uniqueEntries)
                            if (insertResult.isSuccess) {
                                totalAdded = insertResult.getOrDefault(0)
                            } else {
                                Log.e(TAG, "Database insert failed: ${insertResult.exceptionOrNull()?.message}")
                                totalAdded = 0
                            }
                        } else {
                            Log.w(
                                TAG,
                                "Incomplete/invalid download rejected: failedChunks=$networkFailedChunks/$totalChunks, " +
                                    "entries=${validation.uniqueEntries.size}, missing=${validation.missingRequiredDates}"
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    userCancelled = true
                    Log.i(TAG, "Download operation was cancelled: ${e.message}")
                } catch (e: Exception) {
                    Log.e(TAG, "Error downloading timings: ${e.message}", e)
                } finally {
                    withContext(Dispatchers.Main) {
                        try {
                            if (dialog.isShowing && context is Activity && !context.isFinishing && !context.isDestroyed) {
                                dialog.dismiss()
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Error dismissing ProgressDialog: ${e.message}")
                        }
                    }
                }

                if (userCancelled) {
                    Toast.makeText(context, "Download cancelled.", Toast.LENGTH_SHORT).show()
                    onComplete(false, 0)
                } else if (totalAdded > 0) {
                    onComplete(true, totalAdded)
                } else {
                    val errorMessage = when {
                        hasInvalidTimings && !hasServerResponse ->
                            "The server returned invalid timings for the selected timezone. Please verify that your timezone matches your location."
                        networkFailedChunks > 0 && hasServerResponse ->
                            "Download was incomplete ($networkFailedChunks of $totalChunks parts failed). Please try again or generate timings locally."
                        hasInvalidTimings ->
                            "The server returned invalid timings for the selected timezone. Please verify that your timezone matches your location."
                        hasMissingRequiredDates ->
                            "Downloaded data is missing today's timings. Please verify your timezone or generate timings locally."
                        hasServerResponse ->
                            "No timing data returned for this location. Please check coordinates and timezone."
                        else ->
                            "Could not download timings. Please check your internet connection and try again."
                    }
                    Toast.makeText(context, errorMessage, Toast.LENGTH_LONG).show()
                    onComplete(false, 0)
                }
            }
        }

        private fun postRequest(postData: String): String? {
            var urlConnection: HttpURLConnection? = null
            return try {
                val url = URL(API_URL)
                urlConnection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    setRequestProperty("User-Agent", "AgnihotraBuddy/${BuildConfig.VERSION_NAME}")
                }

                urlConnection.outputStream.use { output ->
                    output.write(postData.toByteArray(Charsets.UTF_8))
                }

                val responseCode = urlConnection.responseCode
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    urlConnection.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var totalRead = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalRead += read
                            if (totalRead > MAX_RESPONSE_BYTES) {
                                Log.w(TAG, "Response exceeded $MAX_RESPONSE_BYTES bytes, aborting read")
                                return null
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                } else {
                    Log.e(TAG, "Server returned HTTP response code: $responseCode")
                    null
                }
            } catch (e: SocketTimeoutException) {
                Log.e(TAG, "SocketTimeoutException posting data: ${e.message}")
                null
            } catch (e: Exception) {
                Log.e(TAG, "Exception during POST request: ${e.message}")
                null
            } finally {
                try {
                    urlConnection?.disconnect()
                } catch (_: Exception) {
                }
            }
        }

        data class ParseResult(
            val entries: List<Entrydate>,
            val invalidTimingsDetected: Boolean
        )

        /**
         * Parses the timings JSON response and checks whether timings are astronomically valid.
         */
        fun parseTimingsResult(jsonString: String, locationId: Int): ParseResult {
            val list = mutableListOf<Entrydate>()
            var invalidTimings = false
            try {
                val root = JSONObject(jsonString)
                val rootKeys = root.keys()
                while (rootKeys.hasNext()) {
                    val key = rootKeys.next()
                    val childObj = root.optJSONObject(key) ?: continue

                    // Check if key is a date directly (dd.MM.yyyy)
                    if (isDateKey(key)) {
                        val rise = childObj.optString("rise")
                        val set = childObj.optString("set")
                        val validRise = isValidTime(rise, isSunrise = true)
                        val validSet = isValidTime(set, isSunrise = false)
                        if (validRise && validSet) {
                            list.add(
                                Entrydate(
                                    locationId = locationId,
                                    date = key,
                                    sunrise = rise,
                                    sunset = set
                                )
                            )
                        } else if (rise.isNotEmpty() || set.isNotEmpty()) {
                            invalidTimings = true
                        }
                    } else {
                        // Key is a week number or container object; inspect its child dates
                        val dateKeys = childObj.keys()
                        while (dateKeys.hasNext()) {
                            val dateStr = dateKeys.next()
                            val dayObj = childObj.optJSONObject(dateStr) ?: continue
                            val rise = dayObj.optString("rise")
                            val set = dayObj.optString("set")
                            val validRise = isValidTime(rise, isSunrise = true)
                            val validSet = isValidTime(set, isSunrise = false)
                            if (isDateKey(dateStr) && validRise && validSet) {
                                list.add(
                                    Entrydate(
                                        locationId = locationId,
                                        date = dateStr,
                                        sunrise = rise,
                                        sunset = set
                                    )
                                )
                            } else if (isDateKey(dateStr) && (rise.isNotEmpty() || set.isNotEmpty())) {
                                invalidTimings = true
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing timings JSON: ${e.message}", e)
            }
            return ParseResult(list, invalidTimings)
        }

        fun parseTimingsJson(jsonString: String, locationId: Int): List<Entrydate> {
            return parseTimingsResult(jsonString, locationId).entries
        }

        private fun isDateKey(key: String): Boolean {
            return key.matches(Regex("""^\d{2}\.\d{2}\.\d{4}$"""))
        }

        internal fun isValidTime(time: String, isSunrise: Boolean): Boolean {
            // Must strictly match HH:mm:ss format
            if (!time.matches(Regex("""^\d{2}:\d{2}:\d{2}$"""))) return false
            val hour = time.substring(0, 2).toIntOrNull() ?: return false
            val minute = time.substring(3, 5).toIntOrNull() ?: return false
            val second = time.substring(6, 8).toIntOrNull() ?: return false
            if (minute !in 0..59 || second !in 0..59) return false

            // Astronomical sanity check for Agnihotra timings:
            // Sunrise should be morning (00:00..11:59 to support summer high-latitude sunrises)
            // Sunset should be afternoon/evening (12:00..23:59)
            return if (isSunrise) {
                hour in 0..11
            } else {
                hour in 12..23
            }
        }
    }

    /**
     * Backward-compatible execute function for single chunk execution if needed.
     */
    fun execute(vararg urls: String?) {
        val query = urls.firstOrNull() ?: return
        downloadAllChunks(mcontext, locationnum, progressDialog, listOf(query)) { _, _ -> }
    }
}
