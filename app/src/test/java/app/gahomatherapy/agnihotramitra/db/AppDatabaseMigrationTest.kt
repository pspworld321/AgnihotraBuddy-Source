package app.gahomatherapy.agnihotramitra.db

import androidx.sqlite.db.SupportSQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class AppDatabaseMigrationTest {

    private fun captureExecSqlCalls(action: (SupportSQLiteDatabase) -> Unit): List<String> {
        val executed = mutableListOf<String>()
        val proxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.size == 1 && args[0] is String) {
                executed.add(args[0] as String)
                null
            } else {
                when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Double::class.javaPrimitiveType -> 0.0
                    Float::class.javaPrimitiveType -> 0f
                    else -> null
                }
            }
        } as SupportSQLiteDatabase
        action(proxy)
        return executed
    }

    @Test
    fun migration2To3_hasExpectedVersionsAndSql() {
        assertEquals(2, AppDatabase.MIGRATION_2_3.startVersion)
        assertEquals(3, AppDatabase.MIGRATION_2_3.endVersion)

        val statements = captureExecSqlCalls { db ->
            AppDatabase.MIGRATION_2_3.migrate(db)
        }
        assertEquals(
            listOf(
                AppDatabase.MIGRATION_DEDUP_SQL,
                AppDatabase.MIGRATION_CREATE_INDEX_SQL
            ),
            statements
        )
        assertTrue(AppDatabase.MIGRATION_DEDUP_SQL.contains("DELETE FROM `location_table`"))
        assertTrue(AppDatabase.MIGRATION_CREATE_INDEX_SQL.contains("CREATE UNIQUE INDEX IF NOT EXISTS `index_location_table_locationId_date`"))
    }

    @Test
    fun migration3To4_hasExpectedVersionsAndSql() {
        assertEquals(3, AppDatabase.MIGRATION_3_4.startVersion)
        assertEquals(4, AppDatabase.MIGRATION_3_4.endVersion)

        val statements = captureExecSqlCalls { db ->
            AppDatabase.MIGRATION_3_4.migrate(db)
        }
        assertEquals(
            listOf(
                AppDatabase.MIGRATION_DEDUP_SQL,
                AppDatabase.MIGRATION_CREATE_INDEX_SQL
            ),
            statements
        )
    }
}
