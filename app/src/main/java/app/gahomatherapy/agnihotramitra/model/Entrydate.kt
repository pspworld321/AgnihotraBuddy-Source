package app.gahomatherapy.agnihotramitra.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "location_table",
    indices = [Index(value = ["locationId", "date"], unique = true)]
)
data class Entrydate(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val locationId: Int,
    val date: String,
    val sunrise: String,
    val sunset: String
)
