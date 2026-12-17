package com.litera.app.data.local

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
        validated.close()
    }
}
