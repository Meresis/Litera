package com.litera.app.data.local

import com.google.gson.JsonParser
import com.litera.app.di.DatabaseModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RoomSchemaAndMigrationVerificationTest {

    private fun locateSchemaFile(): File {
        val candidates = listOf(
            File("schemas/com.litera.app.data.local.LiteraDatabase/11.json"),
            File("app/schemas/com.litera.app.data.local.LiteraDatabase/11.json")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Exported Room schema 11.json not found in ${candidates.map { it.absolutePath }}")
    }

    @Test
    fun `exported room schema v11 exists and includes expected tables and columns`() {
        val schemaFile = locateSchemaFile()
        val root = JsonParser.parseString(schemaFile.readText(Charsets.UTF_8)).asJsonObject
        val dbObj = root.getAsJsonObject("database")
        assertEquals(11, dbObj.get("version").asInt)

        val entities = dbObj.getAsJsonArray("entities")
        val tableNames = entities.map { it.asJsonObject.get("tableName").asString }.toSet()
        assertTrue(tableNames.contains("books"))
        assertTrue(tableNames.contains("sagas"))
        assertTrue(tableNames.contains("books_fts"))

        val fts = entities.first { it.asJsonObject.get("tableName").asString == "books_fts" }.asJsonObject
        val ddl = fts.get("createSql").asString.replace("\${TABLE_NAME}", "books_fts")
        val triggers = fts.getAsJsonArray("contentSyncTriggers").map { it.asString }
        assertEquals(4, triggers.size)
        assertTrue(ddl.contains("tokenize=unicode61"))
        assertEquals(listOf(ddl) + triggers, DatabaseModule.fts11Statements)

        val booksEntity = entities.first { it.asJsonObject.get("tableName").asString == "books" }.asJsonObject
        val columnNames = booksEntity.getAsJsonArray("fields")
            .map { it.asJsonObject.get("columnName").asString }
            .toSet()

        assertTrue(columnNames.contains("absItemId"))
        assertTrue(columnNames.contains("progressPercent"))
        assertTrue(columnNames.contains("kindleSource"))
        assertTrue(columnNames.contains("kindleContentId"))
        assertTrue(columnNames.contains("sagaId"))
        assertTrue(columnNames.contains("bookCategory"))
        assertTrue(columnNames.contains("searchNormalized"))
        assertTrue(columnNames.contains("purchasePriceSource"))
    }

    @Test
    fun `database migrations form a contiguous chain from v1 to v11`() {
        val migrations = listOf(
            DatabaseModule.MIGRATION_1_2,
            DatabaseModule.MIGRATION_2_3,
            DatabaseModule.MIGRATION_3_4,
            DatabaseModule.MIGRATION_4_5,
            DatabaseModule.MIGRATION_5_6,
            DatabaseModule.MIGRATION_6_7,
            DatabaseModule.MIGRATION_7_8,
            DatabaseModule.MIGRATION_8_9,
            DatabaseModule.MIGRATION_9_10,
            DatabaseModule.MIGRATION_10_11
        )
        var expectedStart = 1
        for (migration in migrations) {
            assertEquals(expectedStart, migration.startVersion)
            assertEquals(expectedStart + 1, migration.endVersion)
            expectedStart = migration.endVersion
        }
        assertEquals(11, expectedStart)
    }
}
