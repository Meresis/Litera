package com.litera.app.data.backup

import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.domain.model.Book
import com.litera.app.domain.util.SagaNameNormalizer

object BackupRestoreHelper {

    suspend fun restoreBundleToDatabase(
        sagaDao: SagaDao,
        bookDao: BookDao,
        bundle: LiteraBackupBundle,
        replaceExisting: Boolean,
        runInTransaction: suspend (suspend () -> List<Book>) -> List<Book> = { block -> block() }
    ): List<Book> {
        if (bundle.books.isEmpty()) return emptyList()

        return runInTransaction {
            if (replaceExisting) {
                bookDao.deleteAll()
                sagaDao.deleteAll()
            }

        val existingSagas = sagaDao.getAllSagasOnce().toMutableList()
        val oldToNewSagaId = mutableMapOf<Long, Long>()
        val keyToSaga = existingSagas.associateBy { SagaNameNormalizer.normalizeKey(it.name) }.toMutableMap()

        for (saga in bundle.sagas) {
            val key = SagaNameNormalizer.normalizeKey(saga.name)
            if (key.isBlank()) continue
            val already = keyToSaga[key]
            if (already != null) {
                if (saga.id > 0L) oldToNewSagaId[saga.id] = already.id
            } else {
                val toInsert = saga.toEntity().copy(id = if (replaceExisting && saga.id > 0L) saga.id else 0L)
                val insertedId = sagaDao.insert(toInsert)
                val finalEntity = toInsert.copy(id = insertedId)
                keyToSaga[key] = finalEntity
                if (saga.id > 0L) oldToNewSagaId[saga.id] = insertedId
            }
        }

        val resolvedBooks = mutableListOf<Book>()
        for (book in bundle.books) {
            val seriesName = book.seriesName?.trim()?.takeIf { it.isNotEmpty() }
            if (seriesName == null) {
                resolvedBooks.add(book.copy(sagaId = null))
                continue
            }
            val key = SagaNameNormalizer.normalizeKey(seriesName)
            var matchedSaga = book.sagaId?.let { oldId ->
                oldToNewSagaId[oldId]?.let { newId -> keyToSaga.values.firstOrNull { it.id == newId } }
                    ?: keyToSaga.values.firstOrNull { it.id == oldId }
            } ?: keyToSaga[key]

            if (matchedSaga == null && key.isNotBlank()) {
                val cleanName = SagaNameNormalizer.cleanSeriesName(seriesName).ifBlank { seriesName }
                val insertedId = sagaDao.insert(
                    SagaEntity(
                        name = cleanName,
                        mediaType = book.category.name,
                        coverUrl = book.coverUrl
                    )
                )
                matchedSaga = SagaEntity(
                    id = insertedId,
                    name = cleanName,
                    mediaType = book.category.name,
                    coverUrl = book.coverUrl
                )
                keyToSaga[key] = matchedSaga
            }
            resolvedBooks.add(
                book.copy(
                    sagaId = matchedSaga?.id,
                    seriesName = matchedSaga?.name ?: seriesName
                )
            )
        }

        bookDao.upsertAll(resolvedBooks.map { it.toEntity() })
        resolvedBooks
        }
    }
}
