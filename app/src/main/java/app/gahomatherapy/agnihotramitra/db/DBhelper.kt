package app.gahomatherapy.agnihotramitra.db

import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.room.Room
import app.gahomatherapy.agnihotramitra.model.Entrydate
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DBhelper(private val context: Context, private val loc: Int) {

    private val db: AppDatabase = AppDatabase.getDatabase(context)

    private fun recordDbException(e: Throwable) {
        runCatching { FirebaseCrashlytics.getInstance().recordException(e) }
    }

    // Adds a new date entry
    suspend fun addDate(dateEntry: Entrydate) {
        // Running on background thread to avoid blocking the main thread
        Log.d("addDate: ", "addDate: $dateEntry")
        try {
            withContext(Dispatchers.IO) {
                db.entrydateDao().insert(dateEntry)
            }
        } catch (e: android.database.sqlite.SQLiteException) {
            Log.e("DBhelper", "SQLiteException in addDate: ${e.message}", e)
            recordDbException(e)
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in addDate: ${e.message}", e)
            recordDbException(e)
        }
    }

    // Adds a list of date entries in a single batch
    suspend fun addDates(entrydates: List<Entrydate>): Result<Int> {
        if (entrydates.isEmpty()) return Result.success(0)
        Log.d("addDates: ", "addDates count: ${entrydates.size}")
        return try {
            withContext(Dispatchers.IO) {
                val insertedIds = db.entrydateDao().insertAll(entrydates)
                val successCount = insertedIds.count { it > 0 }
                Result.success(successCount)
            }
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in addDates: ${e.message}", e)
            recordDbException(e)
            Result.failure(e)
        }
    }

    // Atomically replaces all records for this location with the provided verified entries
    suspend fun replaceLocationDates(entrydates: List<Entrydate>): Result<Int> {
        if (entrydates.isEmpty()) return Result.success(0)
        Log.d("replaceLocationDates: ", "loc=$loc count=${entrydates.size}")
        return try {
            withContext(Dispatchers.IO) {
                val insertedIds = db.entrydateDao().replaceAllForLocation(loc, entrydates)
                val successCount = insertedIds.count { it > 0 }
                Result.success(successCount)
            }
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in replaceLocationDates: ${e.message}", e)
            recordDbException(e)
            Result.failure(e)
        }
    }

    // Retrieves the last date from the database
    suspend fun getLastDate(): String? {
        return try {
            val entrydate = withContext(Dispatchers.IO) {
                db.entrydateDao().getLastDate(loc)
            }
            entrydate?.date
        } catch (e: android.database.sqlite.SQLiteException) {
            Log.e("DBhelper", "SQLiteException in getLastDate: ${e.message}", e)
            recordDbException(e)
            null
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in getLastDate: ${e.message}", e)
            recordDbException(e)
            null
        }
    }

    // Retrieves a specific date entry
    suspend fun getDate(dateToSearch: String): Entrydate? {
        return try {
            val entrydate = withContext(Dispatchers.IO) {
                db.entrydateDao().getDate(loc, dateToSearch)
            }
            Log.d("getDate: ", "getDate: $entrydate")
            entrydate
        } catch (e: android.database.sqlite.SQLiteException) {
            Log.e("DBhelper", "SQLiteException in getDate: ${e.message}", e)
            recordDbException(e)
            null
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in getDate: ${e.message}", e)
            recordDbException(e)
            null
        }
    }

    // Deletes all records in the current table
    suspend fun deleteAllRecords() {
        try {
            withContext(Dispatchers.IO) {
                db.entrydateDao().deleteAll()
            }
        } catch (e: android.database.sqlite.SQLiteException) {
            Log.e("DBhelper", "SQLiteException in deleteAllRecords: ${e.message}", e)
            recordDbException(e)
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in deleteAllRecords: ${e.message}", e)
            recordDbException(e)
        }
    }

    suspend fun deleteLocationRecord(locationId: Int) {
        Log.d("deleteLocationRecord: ", "deleteLocationRecord: $locationId")
        try {
            withContext(Dispatchers.IO) {
                db.entrydateDao().deleteAllRecordsForLocation(locationId)
            }
        } catch (e: android.database.sqlite.SQLiteException) {
            Log.e("DBhelper", "SQLiteException in deleteLocationRecord: ${e.message}", e)
            recordDbException(e)
        } catch (e: Exception) {
            Log.e("DBhelper", "Exception in deleteLocationRecord: ${e.message}", e)
            recordDbException(e)
        }
    }

    // Checks if the database contains any data
    suspend fun checkDatabase(): Boolean {
        return getLastDate() != null
    }
}
