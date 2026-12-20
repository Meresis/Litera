package com.litera.app.data.local

import com.litera.app.di.DatabaseModule
import org.junit.Assert.*
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiteraDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        LiteraDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun schemaV9CreatesAndValidatesAllTables() {
        helper.createDatabase("litera-schema-v9-test", 9).use { db ->
            db.execSQL(
                "INSERT INTO `sagas` (`name`, `mediaType`, `createdAt`) VALUES ('Fondation', 'BOOK', 1700000000000)"
            )
            db.execSQL(
                "INSERT INTO `books` (" +
                    "`id`, `title`, `authorsJson`, `genresJson`, `customTagsJson`, `mediaType`, " +
                    "`readingStatus`, `rating`, `dateAdded`, `purchaseType`, `isLent`, `palPriority`, " +
                    "`bookCategory`, `metadataLocked`, `sagaId`" +
                    ") VALUES (" +
                    "'book-1', 'Fondation', '[\"Isaac Asimov\"]', '[]', '[]', 'PHYSICAL', " +
                    "'TO_READ', 0.0, 1700000000000, 'NEW', 0, 0, 'BOOK', 0, 1" +
                    ")"
            )
        }
        val validated = helper.runMigrationsAndValidate("litera-schema-v9-test", 9, true)
        validated.use { db ->
            db.execSQL("UPDATE books SET physicalFormat='BROCHE', condition='VERY_GOOD', purchasePrice=10")
            db.execSQL("""
                INSERT INTO books (id,title,authorsJson,genresJson,customTagsJson,mediaType,readingStatus,
                    rating,dateAdded,purchaseType,isLent,palPriority,bookCategory,metadataLocked,
                    absItemId,purchasePrice,physicalFormat,condition)
                SELECT 'audio','Été','[]','[]','[]','DIGITAL','TO_READ',0,1,'NEW',0,0,'AUDIOBOOK',0,
                    'abs1',14.95,'BROCHE','VERY_GOOD'
            """.trimIndent())
        }
        helper.runMigrationsAndValidate("litera-schema-v9-test", 10, true, DatabaseModule.MIGRATION_9_10).use { db ->
            db.query("SELECT purchasePriceSource, purchasePrice, physicalFormat, condition FROM books ORDER BY id").use {
                assertTrue(it.moveToFirst())
                assertEquals("ESTIMATED", it.getString(0))
                assertEquals(14.95, it.getDouble(1), 0.001)
                assertTrue(it.isNull(2) && it.isNull(3))
                assertTrue(it.moveToNext())
                assertEquals("CONFIRMED", it.getString(0))
                assertEquals(10.0, it.getDouble(1), 0.001)
                assertEquals("BROCHE", it.getString(2))
                assertEquals("VERY_GOOD", it.getString(3))
            }
        }
        helper.runMigrationsAndValidate("litera-schema-v9-test", 11, true, DatabaseModule.MIGRATION_10_11).use { db ->
            fun matches(term: String) = db.query(
                "SELECT docid FROM books_fts WHERE books_fts MATCH ?", arrayOf(term)
            ).use { it.count }
            assertEquals(1, matches("ete*"))
            db.execSQL("UPDATE books SET title='Cœur', searchNormalized='coeur' WHERE id='audio'")
            assertEquals(0, matches("ete*"))
            assertEquals(1, matches("coeur*"))
            db.execSQL("DELETE FROM books WHERE id='audio'")
            assertEquals(0, matches("coeur*"))
        }
    }
}
