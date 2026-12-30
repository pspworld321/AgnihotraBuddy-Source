package app.gahomatherapy.agnihotramitra.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.gahomatherapy.agnihotramitra.model.Entrydate

@Database(entities = [Entrydate::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun entrydateDao(): EntrydateDao

    companion object {
        internal const val MIGRATION_DEDUP_SQL =
            "DELETE FROM `location_table` WHERE `id` NOT IN (SELECT MAX(`id`) FROM `location_table` GROUP BY `locationId`, `date`)"
        internal const val MIGRATION_CREATE_INDEX_SQL =
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_location_table_locationId_date` ON `location_table` (`locationId`, `date`)"

        private fun ensureUniqueLocationDateIndex(db: SupportSQLiteDatabase) {
            db.execSQL(MIGRATION_DEDUP_SQL)
            db.execSQL(MIGRATION_CREATE_INDEX_SQL)
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureUniqueLocationDateIndex(db)
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                ensureUniqueLocationDateIndex(db)
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "AgnihotraDB"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}