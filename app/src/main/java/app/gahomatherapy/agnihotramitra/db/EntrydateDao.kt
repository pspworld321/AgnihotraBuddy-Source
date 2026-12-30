package app.gahomatherapy.agnihotramitra.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.gahomatherapy.agnihotramitra.model.Entrydate

@Dao
interface EntrydateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entrydate: Entrydate)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entrydates: List<Entrydate>): List<Long>

    @Query("SELECT * FROM location_table WHERE locationId = :locationId ORDER BY id DESC LIMIT 1")
    suspend fun getLastDate(locationId: Int): Entrydate?

    @Query("SELECT * FROM location_table WHERE locationId = :locationId AND date = :date")
    suspend fun getDate(locationId: Int, date: String): Entrydate?

    @Query("DELETE FROM location_table")
    suspend fun deleteAll()

    @Query("DELETE FROM location_table WHERE locationId = :locationId")
    suspend fun deleteAllRecordsForLocation(locationId: Int)

    @Query("DELETE FROM location_table WHERE date = :date")
    suspend fun deleteDate(date: String)

    @Transaction
    suspend fun replaceAllForLocation(locationId: Int, entrydates: List<Entrydate>): List<Long> {
        deleteAllRecordsForLocation(locationId)
        return insertAll(entrydates)
    }
}
