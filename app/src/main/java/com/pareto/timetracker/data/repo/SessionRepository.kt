package com.pareto.timetracker.data.repo

import androidx.room.withTransaction
import com.pareto.timetracker.data.db.AppDatabase
import com.pareto.timetracker.data.db.CategoryDao
import com.pareto.timetracker.data.db.HistoryRow
import com.pareto.timetracker.data.db.SessionDao
import com.pareto.timetracker.data.db.SessionEntity
import com.pareto.timetracker.data.pool.AppInfo
import com.pareto.timetracker.data.pool.EventLogger
import com.pareto.timetracker.data.pool.PoolRepository
import com.pareto.timetracker.data.pool.jsonOf
import com.pareto.timetracker.domain.EndReason
import com.pareto.timetracker.domain.EventType
import com.pareto.timetracker.domain.StartSource
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed interface AddManualResult {
    data class Success(val sessionId: Long) : AddManualResult
    data object CategoryMissing : AddManualResult
}

/**
 * Geçmiş ekranı: günün kayıtlarını listeler, sonradan elle kayıt ekler ve herhangi bir kaydı siler.
 * Her değişiklik olay günlüğüne yazılır ve etkilenen günlerin dondurulmuş günlük hedef durumları yeniden hesaplanır.
 */
@Singleton
class SessionRepository @Inject constructor(
    private val db: AppDatabase,
    private val sessionDao: SessionDao,
    private val categoryDao: CategoryDao,
    private val poolRepository: PoolRepository,
    private val eventLogger: EventLogger,
    private val appInfo: AppInfo,
) {
    fun observeInRange(fromMs: Long, toMs: Long): Flow<List<HistoryRow>> =
        sessionDao.observeInRange(fromMs, toMs)

    /** [fromMs, toMs) ile çakışan kayıtlar (uyarı için; kaydı engellemez). */
    suspend fun findOverlaps(fromMs: Long, toMs: Long): List<HistoryRow> =
        sessionDao.getInRange(fromMs, toMs)

    /** Form ön doldurma: bu kategoride en son elle girilen kayıt; yoksa herhangi bir kategorideki en sonuncusu. */
    suspend fun lastManual(categoryId: Long): SessionEntity? =
        sessionDao.lastByCategoryAndSource(categoryId, StartSource.MANUAL_ENTRY)
            ?: sessionDao.lastBySource(StartSource.MANUAL_ENTRY)

    suspend fun addManual(categoryId: Long, startedAt: Long, endedAt: Long): AddManualResult {
        val category = categoryDao.getById(categoryId) ?: return AddManualResult.CategoryMissing
        // Geçmiş günler değişiklikten önce mevcut haliyle dondurulsun, sonra etkilenenler yeniden hesaplanır.
        poolRepository.freezeCompletedDays()

        val uuid = UUID.randomUUID().toString()
        val sessionId = db.withTransaction {
            val id = sessionDao.insert(
                SessionEntity(
                    categoryId = categoryId,
                    uuid = uuid,
                    startedAt = startedAt,
                    endedAt = endedAt,
                    endReason = EndReason.MANUAL_ENTRY,
                    startSource = StartSource.MANUAL_ENTRY,
                    categoryName = category.name,
                    categoryTag = category.tag,
                    categoryColorIndex = category.colorIndex,
                    tzOffsetSeconds = appInfo.tzOffsetSeconds(startedAt),
                    appVersion = appInfo.versionName,
                ),
            )
            eventLogger.log(
                type = EventType.SESSION_ADDED_MANUALLY,
                categoryId = categoryId,
                payload = jsonOf("session_uuid" to uuid, "started_at" to startedAt, "ended_at" to endedAt),
            )
            id
        }
        poolRepository.refreshFrozenDays(startedAt, endedAt)
        return AddManualResult.Success(sessionId)
    }

    suspend fun delete(sessionId: Long) {
        val session = sessionDao.getById(sessionId) ?: return
        poolRepository.freezeCompletedDays()
        db.withTransaction {
            sessionDao.deleteById(sessionId)
            eventLogger.log(
                type = EventType.SESSION_DELETED,
                categoryId = session.categoryId,
                payload = jsonOf(
                    "session_uuid" to session.uuid,
                    "started_at" to session.startedAt,
                    "ended_at" to session.endedAt,
                    "start_source" to session.startSource.name,
                    "end_reason" to session.endReason.name,
                    "focus_rating" to session.focusRating,
                ),
            )
        }
        poolRepository.refreshFrozenDays(session.startedAt, session.endedAt)
    }
}
