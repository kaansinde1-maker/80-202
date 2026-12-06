package com.pareto.timetracker.data.repo

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.pareto.timetracker.data.db.AppDatabase
import com.pareto.timetracker.data.db.CategoryDao
import com.pareto.timetracker.data.db.CategoryEntity
import com.pareto.timetracker.data.db.SessionDao
import com.pareto.timetracker.data.db.SessionEntity
import com.pareto.timetracker.data.pool.AppInfo
import com.pareto.timetracker.data.pool.EventLogger
import com.pareto.timetracker.data.pool.ImportedSession
import com.pareto.timetracker.data.pool.PoolRepository
import com.pareto.timetracker.data.pool.SessionCsvImporter
import com.pareto.timetracker.data.pool.SessionCsvParseResult
import com.pareto.timetracker.data.pool.jsonOf
import com.pareto.timetracker.domain.EndReason
import com.pareto.timetracker.domain.EventType
import com.pareto.timetracker.domain.StartSource
import com.pareto.timetracker.domain.Tag
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ImportResult {
    data class Success(
        val imported: Int,
        /** Zaten var olduğu için atlanan satırlar (aynı dosyayı tekrar içe aktarmak güvenlidir). */
        val duplicates: Int,
        /** Okunamayan satırlar. */
        val invalid: Int,
        val categoriesCreated: Int,
    ) : ImportResult

    /** Dosyada start/end/category sütunları yok. */
    data object Unrecognized : ImportResult

    data object Failed : ImportResult
}

/**
 * Dışa aktarılan oturum CSV'sini geri yükler (uygulamayı silip yeniden kurduktan sonra).
 * Birleştirerek ekler: mevcut veriyi silmez, aynı oturumu iki kez eklemez. Eksik kategoriler dosyadaki
 * ad/etiket/renk bilgisiyle oluşturulur. Hedefler CSV'de olmadığı için geri yüklenmez.
 */
@Singleton
class ImportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val sessionDao: SessionDao,
    private val categoryDao: CategoryDao,
    private val poolRepository: PoolRepository,
    private val eventLogger: EventLogger,
    private val appInfo: AppInfo,
) {
    suspend fun importFrom(uri: Uri): ImportResult = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        } ?: return@withContext ImportResult.Failed

        val parsed = SessionCsvImporter.parse(text)
        if (!parsed.recognized) return@withContext ImportResult.Unrecognized

        try {
            importParsed(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Import failed", e)
            ImportResult.Failed
        }
    }

    private suspend fun importParsed(parsed: SessionCsvParseResult): ImportResult {
        // Geçmiş günler mevcut haliyle dondurulsun; ekleme sonrası etkilenenler yeniden hesaplanır.
        poolRepository.freezeCompletedDays()

        val categoriesByKey = categoryDao.getAll().associateBy { it.nameKey }.toMutableMap()
        val knownUuids = sessionDao.getAllUuids().toHashSet()
        val knownKeys = sessionDao.getAllKeys()
            .map { Triple(it.categoryId, it.startedAt, it.endedAt) }
            .toHashSet()
        val now = System.currentTimeMillis()

        var imported = 0
        var duplicates = 0
        var categoriesCreated = 0
        var minStart = Long.MAX_VALUE
        var maxEnd = Long.MIN_VALUE

        db.withTransaction {
            // Kategoriler: dosyadaki ilk görünüş sırasıyla, eksik olanlar oluşturulur.
            val byName = parsed.sessions.groupBy { CategoryRepository.nameKey(it.categoryName) }
            for ((key, rows) in byName) {
                if (key in categoriesByKey) continue
                val first = rows.first()
                val tag = rows.firstNotNullOfOrNull { it.tag ?: it.snapshotTag } ?: Tag.INVESTMENT
                val entity = CategoryEntity(
                    name = first.categoryName,
                    nameKey = key,
                    tag = tag,
                    colorIndex = rows.firstNotNullOfOrNull { it.snapshotColorIndex } ?: 0,
                    isArchived = rows.all { it.archived },
                    // Varsayılan kategorilerden sonra gelsin.
                    createdAt = now + categoriesCreated,
                )
                val id = categoryDao.insert(entity)
                categoriesByKey[key] = entity.copy(id = id)
                categoriesCreated++
            }

            for (session in parsed.sessions) {
                val category = categoriesByKey.getValue(CategoryRepository.nameKey(session.categoryName))
                val uuid = session.uuid ?: UUID.randomUUID().toString()
                val key = Triple(category.id, session.startedAt, session.endedAt)
                if (uuid in knownUuids || key in knownKeys) {
                    duplicates++
                    continue
                }
                sessionDao.insert(toEntity(session, category, uuid))
                knownUuids += uuid
                knownKeys += key
                imported++
                if (session.startedAt < minStart) minStart = session.startedAt
                if (session.endedAt > maxEnd) maxEnd = session.endedAt
            }

            eventLogger.log(
                type = EventType.DATA_IMPORTED,
                payload = jsonOf(
                    "imported" to imported,
                    "duplicates" to duplicates,
                    "invalid" to parsed.invalidRows,
                    "categories_created" to categoriesCreated,
                ),
            )
        }

        if (imported > 0) poolRepository.refreshFrozenDays(minStart, maxEnd)
        return ImportResult.Success(imported, duplicates, parsed.invalidRows, categoriesCreated)
    }

    private fun toEntity(session: ImportedSession, category: CategoryEntity, uuid: String) = SessionEntity(
        categoryId = category.id,
        uuid = uuid,
        startedAt = session.startedAt,
        endedAt = session.endedAt,
        endReason = session.endReason ?: EndReason.MANUAL_ENTRY,
        startSource = session.startSource ?: StartSource.MANUAL_ENTRY,
        focusRating = session.focusRating,
        categoryName = session.snapshotName ?: category.name,
        categoryTag = session.snapshotTag ?: category.tag,
        categoryColorIndex = session.snapshotColorIndex ?: category.colorIndex,
        tzOffsetSeconds = session.tzOffsetSeconds,
        appVersion = session.appVersion ?: appInfo.versionName,
    )

    private companion object {
        const val TAG = "ImportRepository"
    }
}
