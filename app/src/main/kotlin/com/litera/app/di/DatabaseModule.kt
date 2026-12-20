package com.litera.app.di

import com.litera.app.domain.util.SearchTextNormalizer
import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers
import com.litera.app.data.local.LibraryProjectionDao
import com.litera.app.data.local.LiteraDatabase
import com.litera.app.data.local.SagaDao
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.util.SagaNameNormalizer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE books ADD COLUMN palPriority INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `asin` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_asin` ON `books` (`asin`)")
            db.execSQL("DROP TABLE IF EXISTS `books_fts`")
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `books_fts` USING FTS4(" +
                    "`title` TEXT NOT NULL, `subtitle` TEXT, `authorsJson` TEXT NOT NULL, " +
                    "`seriesName` TEXT, `isbn13` TEXT, `isbn10` TEXT, `asin` TEXT, " +
                    "`description` TEXT, `personalNotes` TEXT, `publisher` TEXT, " +
                    "`genresJson` TEXT NOT NULL, `customTagsJson` TEXT NOT NULL, content=`books`)"
            )
            db.execSQL("INSERT INTO `books_fts`(`books_fts`) VALUES('rebuild')")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `sagas` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`mediaType` TEXT NOT NULL, " +
                    "`totalExpectedVolumes` INTEGER, " +
                    "`description` TEXT, " +
                    "`coverUrl` TEXT, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_sagas_name` ON `sagas` (`name`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_sagas_mediaType` ON `sagas` (`mediaType`)")

            db.execSQL("ALTER TABLE `books` ADD COLUMN `bookCategory` TEXT NOT NULL DEFAULT 'BOOK'")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `illustrator` TEXT")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `colorist` TEXT")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `narrator` TEXT")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `durationMinutes` INTEGER")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `audioSource` TEXT")
            db.execSQL(
                "ALTER TABLE `books` ADD COLUMN `sagaId` INTEGER " +
                    "REFERENCES `sagas`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_bookCategory` ON `books` (`bookCategory`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_sagaId` ON `books` (`sagaId`)")

            // Classification rétroactive des BD et Livres Audio déjà saisis
            db.execSQL("UPDATE `books` SET `bookCategory` = '${BookCategory.COMIC.name}' WHERE `physicalFormat` = 'BD_MANGA'")
            db.execSQL("UPDATE `books` SET `bookCategory` = '${BookCategory.AUDIOBOOK.name}' WHERE `digitalFormat` = 'AUDIOBOOK'")

            // Migration automatique des noms de séries existants vers la table sagas
            val now = System.currentTimeMillis()
            data class LegacyRow(val id: String, val seriesName: String, val category: String, val coverUrl: String?)
            val legacyRows = mutableListOf<LegacyRow>()
            db.query(
                "SELECT `id`, `seriesName`, `bookCategory`, `coverUrl` FROM `books` " +
                    "WHERE `seriesName` IS NOT NULL AND TRIM(`seriesName`) != ''"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    legacyRows.add(
                        LegacyRow(
                            id = cursor.getString(0),
                            seriesName = cursor.getString(1).trim(),
                            category = cursor.getString(2) ?: BookCategory.BOOK.name,
                            coverUrl = cursor.getString(3)
                        )
                    )
                }
            }

            val sagaIdsByKey = mutableMapOf<String, Long>()
            for (row in legacyRows) {
                val key = SagaNameNormalizer.normalizeKey(row.seriesName)
                if (key.isBlank()) continue
                val sagaId = sagaIdsByKey.getOrPut(key) {
                    db.execSQL(
                        "INSERT INTO `sagas` (`name`, `mediaType`, `coverUrl`, `createdAt`) VALUES (?, ?, ?, ?)",
                        arrayOf<Any?>(row.seriesName, row.category, row.coverUrl?.takeIf { it.isNotBlank() }, now)
                    )
                    db.query("SELECT last_insert_rowid()").use { c ->
                        if (c.moveToFirst()) c.getLong(0) else 0L
                    }
                }
                if (sagaId > 0L) {
                    db.execSQL(
                        "UPDATE `books` SET `sagaId` = ? WHERE `id` = ?",
                        arrayOf<Any>(sagaId, row.id)
                    )
                }
            }

            // Reconstruction FTS4 avec les champs BD / Audio
            db.execSQL("DROP TABLE IF EXISTS `books_fts`")
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `books_fts` USING FTS4(" +
                    "`title` TEXT NOT NULL, `subtitle` TEXT, `authorsJson` TEXT NOT NULL, " +
                    "`seriesName` TEXT, `isbn13` TEXT, `isbn10` TEXT, `asin` TEXT, " +
                    "`description` TEXT, `personalNotes` TEXT, `publisher` TEXT, " +
                    "`genresJson` TEXT NOT NULL, `customTagsJson` TEXT NOT NULL, " +
                    "`illustrator` TEXT, `colorist` TEXT, `narrator` TEXT, content=`books`)"
            )
            db.execSQL("INSERT INTO `books_fts`(`books_fts`) VALUES('rebuild')")
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `metadataLocked` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** Réparation des livres audio enregistrés à tort dans la catégorie « Romans » (aucun changement de schéma). */
    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "UPDATE `books` SET `bookCategory` = '${BookCategory.AUDIOBOOK.name}', `digitalFormat` = 'AUDIOBOOK' " +
                    "WHERE `bookCategory` != '${BookCategory.AUDIOBOOK.name}' AND `mediaType` = 'DIGITAL' AND (" +
                    "`digitalFormat` = 'AUDIOBOOK' " +
                    "OR LOWER(COALESCE(`platform`, '')) LIKE '%audible%' " +
                    "OR LOWER(COALESCE(`audioSource`, '')) LIKE '%audible%' " +
                    "OR COALESCE(`durationMinutes`, 0) > 0 " +
                    "OR TRIM(COALESCE(`narrator`, '')) != '')"
            )
        }
    }

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `absItemId` TEXT")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `progressPercent` REAL")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `lastAbsSyncAt` INTEGER")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_absItemId` ON `books` (`absItemId`)")
        }
    }

    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `kindleSource` TEXT")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `kindleContentId` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_books_kindleContentId` ON `books` (`kindleContentId`)")
        }
    }

    val MIGRATION_8_9 = object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val updates = mutableListOf<Pair<String, String>>()
            val cursor = db.query("SELECT `id`, `genresJson` FROM `books`")
            cursor.use { c ->
                val idIdx = c.getColumnIndex("id")
                val genresIdx = c.getColumnIndex("genresJson")
                while (c.moveToNext()) {
                    val id = if (idIdx >= 0) c.getString(idIdx) else continue
                    val rawJson = if (genresIdx >= 0) c.getString(genresIdx) else null
                    if (rawJson.isNullOrBlank()) continue
                    val parsed = BookMappers.decodeStringList(rawJson)
                    val normalized = com.litera.app.domain.util.GenreShelfCatalog.normalizeGenreList(parsed)
                    val newJson = BookMappers.encodeStringList(normalized)
                    if (newJson != rawJson) {
                        updates.add(id to newJson)
                    }
                }
            }
            updates.forEach { (id, newJson) ->
                db.execSQL("UPDATE `books` SET `genresJson` = ? WHERE `id` = ?", arrayOf(newJson, id))
            }
        }
    }

    val MIGRATION_9_10 = object : Migration(9, 10) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `books` ADD COLUMN `purchasePriceSource` TEXT")
            db.execSQL("UPDATE `books` SET `physicalFormat` = NULL, `condition` = NULL WHERE `mediaType` = 'DIGITAL'")
            db.execSQL("""
                UPDATE books SET purchasePriceSource = CASE
                    WHEN readingStatus = 'WISHLIST'
                        OR (purchasePrice IS NULL AND purchaseType NOT IN ('GIFT', 'BORROWED')) THEN 'UNKNOWN'
                    WHEN absItemId IS NOT NULL AND TRIM(absItemId) != '' AND purchaseType = 'NEW'
                        AND purchasePrice IS NOT NULL
                        AND ABS(purchasePrice - COALESCE(publisherPrice, 14.95)) < 0.001
                        AND ABS(purchasePrice - 14.95) < 0.001 THEN 'ESTIMATED'
                    ELSE 'CONFIRMED'
                END
            """.trimIndent())
        }
    }

    // Keep Room's table-name substitution and trigger literals aligned with 11.json.
    private const val TABLE_NAME = "books_fts"
    internal val fts11Statements = listOf(
        "CREATE VIRTUAL TABLE IF NOT EXISTS `${TABLE_NAME}` USING FTS4(`title` TEXT NOT NULL, `subtitle` TEXT, `authorsJson` TEXT NOT NULL, `seriesName` TEXT, `isbn13` TEXT, `isbn10` TEXT, `asin` TEXT, `description` TEXT, `personalNotes` TEXT, `publisher` TEXT, `genresJson` TEXT NOT NULL, `customTagsJson` TEXT NOT NULL, `illustrator` TEXT, `colorist` TEXT, `narrator` TEXT, `searchNormalized` TEXT NOT NULL, tokenize=unicode61, content=`books`)",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_books_fts_BEFORE_UPDATE BEFORE UPDATE ON `books` BEGIN DELETE FROM `books_fts` WHERE `docid`=OLD.`rowid`; END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_books_fts_BEFORE_DELETE BEFORE DELETE ON `books` BEGIN DELETE FROM `books_fts` WHERE `docid`=OLD.`rowid`; END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_books_fts_AFTER_UPDATE AFTER UPDATE ON `books` BEGIN INSERT INTO `books_fts`(`docid`, `title`, `subtitle`, `authorsJson`, `seriesName`, `isbn13`, `isbn10`, `asin`, `description`, `personalNotes`, `publisher`, `genresJson`, `customTagsJson`, `illustrator`, `colorist`, `narrator`, `searchNormalized`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`subtitle`, NEW.`authorsJson`, NEW.`seriesName`, NEW.`isbn13`, NEW.`isbn10`, NEW.`asin`, NEW.`description`, NEW.`personalNotes`, NEW.`publisher`, NEW.`genresJson`, NEW.`customTagsJson`, NEW.`illustrator`, NEW.`colorist`, NEW.`narrator`, NEW.`searchNormalized`); END",
        "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_books_fts_AFTER_INSERT AFTER INSERT ON `books` BEGIN INSERT INTO `books_fts`(`docid`, `title`, `subtitle`, `authorsJson`, `seriesName`, `isbn13`, `isbn10`, `asin`, `description`, `personalNotes`, `publisher`, `genresJson`, `customTagsJson`, `illustrator`, `colorist`, `narrator`, `searchNormalized`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`subtitle`, NEW.`authorsJson`, NEW.`seriesName`, NEW.`isbn13`, NEW.`isbn10`, NEW.`asin`, NEW.`description`, NEW.`personalNotes`, NEW.`publisher`, NEW.`genresJson`, NEW.`customTagsJson`, NEW.`illustrator`, NEW.`colorist`, NEW.`narrator`, NEW.`searchNormalized`); END"
    )

    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (event in listOf("BEFORE_UPDATE", "BEFORE_DELETE", "AFTER_UPDATE", "AFTER_INSERT")) {
                db.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_books_fts_$event")
            }
            db.execSQL("DROP TABLE IF EXISTS `books_fts`")
            db.execSQL("ALTER TABLE `books` ADD COLUMN `searchNormalized` TEXT NOT NULL DEFAULT ''")

            val select = """
                SELECT id, title, subtitle, authorsJson, seriesName, publisher, genresJson, customTagsJson,
                       illustrator, colorist, narrator, description, personalNotes, isbn13, isbn10, asin
                FROM books ORDER BY rowid
            """.trimIndent()
            db.compileStatement("UPDATE books SET searchNormalized = ? WHERE id = ?").use { update ->
                db.query(select).use { cursor ->
                    fun list(index: Int) = BookMappers.decodeStringList(cursor.getString(index)).joinToString(" ")
                    while (cursor.moveToNext()) {
                        val index = SearchTextNormalizer.buildBookSearchIndex(
                            cursor.getString(1), cursor.getString(2), list(3), cursor.getString(4),
                            cursor.getString(5), list(6), list(7), cursor.getString(8), cursor.getString(9),
                            cursor.getString(10), cursor.getString(11), cursor.getString(12), cursor.getString(13),
                            cursor.getString(14), cursor.getString(15)
                        )
                        update.bindString(1, index)
                        update.bindString(2, cursor.getString(0))
                        update.executeUpdateDelete()
                    }
                }
            }
            fts11Statements.forEach { db.execSQL(it) }
            db.execSQL("INSERT INTO `books_fts`(`books_fts`) VALUES('rebuild')")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): LiteraDatabase {
        return Room.databaseBuilder(
            context,
            LiteraDatabase::class.java,
            "litera_library.db"
        )
            .addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11
            )
            .build()
    }

    @Provides
    fun provideBookDao(database: LiteraDatabase): BookDao = database.bookDao()

    @Provides
    fun provideSagaDao(database: LiteraDatabase): SagaDao = database.sagaDao()

    @Provides
    fun provideLibraryProjectionDao(database: LiteraDatabase): LibraryProjectionDao =
        database.libraryProjectionDao()
}
