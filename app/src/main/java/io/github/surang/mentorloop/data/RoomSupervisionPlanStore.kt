package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.domain.model.CheckinIntent
import io.github.surang.mentorloop.domain.model.CheckinStatus
import io.github.surang.mentorloop.domain.model.PlanSource
import io.github.surang.mentorloop.domain.model.PlanStatus
import io.github.surang.mentorloop.domain.model.SupervisionCheckin
import io.github.surang.mentorloop.domain.model.SupervisionPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Entity(
    tableName = "supervision_plans",
    indices = [Index(value = ["date"], unique = true)],
)
data class SupervisionPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val date: String,
    val generatedAt: Long,
    val source: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "supervision_checkins",
    foreignKeys = [
        ForeignKey(
            entity = SupervisionPlanEntity::class,
            parentColumns = ["id"],
            childColumns = ["planId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("planId")],
)
data class SupervisionCheckinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val planId: Long,
    val windowStart: String,
    val windowEnd: String,
    val scheduledTime: String?,
    val intent: String,
    val draft: String,
    val status: String,
    val linkedTodoId: Long? = null,
    val skipReason: String? = null,
    val sentMessageId: Long? = null,
    @ColumnInfo(defaultValue = "0") val isFollowUp: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SupervisionPlanWithCheckins(
    @Embedded val plan: SupervisionPlanEntity,
    @Relation(parentColumn = "id", entityColumn = "planId")
    val checkins: List<SupervisionCheckinEntity>,
)

@Dao
interface SupervisionPlanDao {
    @Transaction
    @Query("SELECT * FROM supervision_plans ORDER BY date ASC")
    fun observeAllWithCheckins(): Flow<List<SupervisionPlanWithCheckins>>

    @Transaction
    @Query("SELECT * FROM supervision_plans WHERE date = :date LIMIT 1")
    fun observePlanWithCheckins(date: String): Flow<SupervisionPlanWithCheckins?>

    @Transaction
    @Query("SELECT * FROM supervision_plans WHERE date = :date LIMIT 1")
    suspend fun loadPlanWithCheckins(date: String): SupervisionPlanWithCheckins?

    @Query("SELECT * FROM supervision_plans WHERE date = :date LIMIT 1")
    suspend fun loadPlan(date: String): SupervisionPlanEntity?

    @Query("SELECT * FROM supervision_checkins WHERE planId = :planId ORDER BY windowStart ASC, id ASC")
    suspend fun loadCheckins(planId: Long): List<SupervisionCheckinEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlan(entity: SupervisionPlanEntity): Long

    @Update
    suspend fun updatePlan(entity: SupervisionPlanEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCheckins(entities: List<SupervisionCheckinEntity>): List<Long>

    @Update
    suspend fun updateCheckin(entity: SupervisionCheckinEntity)

    @Query("DELETE FROM supervision_checkins WHERE id = :id")
    suspend fun deleteCheckin(id: Long)

    @Query("DELETE FROM supervision_plans WHERE id = :id")
    suspend fun deletePlan(id: Long)

    @Query("DELETE FROM supervision_plans")
    suspend fun deleteAllPlans()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlans(entities: List<SupervisionPlanEntity>): List<Long>
}

class RoomSupervisionPlanStore(
    private val database: MentorLoopDatabase,
) : SupervisionPlanStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.supervisionPlanDao()

    override val plans: Flow<List<SupervisionPlan>> = dao.observeAllWithCheckins().map { rows ->
        rows.map { it.toDomain() }.sortedBy { it.date }
    }

    override fun observePlan(date: LocalDate): Flow<SupervisionPlan?> =
        dao.observePlanWithCheckins(date.toString()).map { row -> row?.toDomain() }

    override suspend fun loadPlan(date: LocalDate): SupervisionPlan? =
        dao.loadPlanWithCheckins(date.toString())?.toDomain()

    override suspend fun save(plan: SupervisionPlan): SupervisionPlan = database.withTransaction {
        val dateKey = plan.date.toString()
        val existingPlan = dao.loadPlan(dateKey)
        val planId = if (existingPlan == null) {
            dao.insertPlan(plan.toEntity())
        } else {
            dao.updatePlan(plan.toEntity().copy(id = existingPlan.id))
            existingPlan.id
        }
        val existingCheckins = dao.loadCheckins(planId)
        val existingById = existingCheckins.associateBy { it.id }
        val incomingExistingIds = plan.checkins
            .map { it.id }
            .filter { it != 0L && it in existingById }
            .toSet()
        existingCheckins
            .filterNot { it.id in incomingExistingIds }
            .forEach { dao.deleteCheckin(it.id) }

        val savedCheckins = mutableListOf<SupervisionCheckin>()
        plan.checkins.forEach { checkin ->
            if (checkin.id != 0L && checkin.id in incomingExistingIds) {
                val entity = checkin.toEntity(planId)
                dao.updateCheckin(entity)
                savedCheckins += entity.toDomain()
            } else {
                val newId = dao.insertCheckins(listOf(checkin.toEntity(planId).copy(id = 0L))).single()
                savedCheckins += checkin.copy(id = newId)
            }
        }
        plan.copy(
            id = planId,
            checkins = sortCheckins(savedCheckins),
        )
    }

    override suspend fun replaceAll(plans: List<SupervisionPlan>) {
        database.withTransaction {
            dao.deleteAllPlans()
            plans.forEach { plan ->
                val planId = dao.insertPlan(plan.toEntity())
                if (plan.checkins.isNotEmpty()) {
                    dao.insertCheckins(plan.checkins.map { it.toEntity(planId) })
                }
            }
        }
    }

    override suspend fun clear() {
        dao.deleteAllPlans()
    }

    private fun sortCheckins(checkins: List<SupervisionCheckin>): List<SupervisionCheckin> =
        checkins.sortedWith(
            compareBy<SupervisionCheckin> { it.windowStart }
                .thenBy { it.windowEnd }
                .thenBy { it.id },
        )
}

private fun SupervisionPlan.toEntity(): SupervisionPlanEntity = SupervisionPlanEntity(
    id = id,
    date = date.toString(),
    generatedAt = generatedAt,
    source = source.name,
    status = status.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun SupervisionCheckin.toEntity(planId: Long): SupervisionCheckinEntity = SupervisionCheckinEntity(
    id = id,
    planId = planId,
    windowStart = windowStart.format(TIME_FORMATTER),
    windowEnd = windowEnd.format(TIME_FORMATTER),
    scheduledTime = scheduledTime?.format(TIME_FORMATTER),
    intent = intent.name,
    draft = draft,
    status = status.name,
    linkedTodoId = linkedTodoId,
    skipReason = skipReason,
    sentMessageId = sentMessageId,
    isFollowUp = isFollowUp,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun SupervisionPlanWithCheckins.toDomain(): SupervisionPlan = SupervisionPlan(
    id = plan.id,
    date = LocalDate.parse(plan.date),
    generatedAt = plan.generatedAt,
    source = PlanSource.entries.firstOrNull { it.name == plan.source } ?: PlanSource.Fallback,
    status = PlanStatus.entries.firstOrNull { it.name == plan.status } ?: PlanStatus.Active,
    checkins = checkins
        .map { it.toDomain() }
        .sortedWith(
            compareBy<SupervisionCheckin> { it.windowStart }
                .thenBy { it.windowEnd }
                .thenBy { it.id },
        ),
    createdAt = plan.createdAt,
    updatedAt = plan.updatedAt,
)

private fun SupervisionCheckinEntity.toDomain(): SupervisionCheckin = SupervisionCheckin(
    id = id,
    windowStart = parseStoredTime(windowStart) ?: LocalTime.MIDNIGHT,
    windowEnd = parseStoredTime(windowEnd) ?: LocalTime.MIDNIGHT,
    scheduledTime = scheduledTime?.let(::parseStoredTime),
    intent = CheckinIntent.entries.firstOrNull { it.name == intent } ?: CheckinIntent.Plan,
    draft = draft,
    status = CheckinStatus.entries.firstOrNull { it.name == status } ?: CheckinStatus.Planned,
    linkedTodoId = linkedTodoId,
    skipReason = skipReason,
    sentMessageId = sentMessageId,
    isFollowUp = isFollowUp,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun parseStoredTime(raw: String): LocalTime? =
    runCatching { LocalTime.parse(raw, TIME_FORMATTER) }.getOrNull()
