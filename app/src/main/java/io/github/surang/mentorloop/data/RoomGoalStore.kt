package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.domain.model.Goal
import io.github.surang.mentorloop.domain.model.GoalPriority
import io.github.surang.mentorloop.domain.model.GoalStatus
import io.github.surang.mentorloop.domain.model.GoalTemplateKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String,
    val category: String,
    val deadline: String,
    val priority: String,
    val status: String,
    val template: String?,
    val subjects: String,
    val dailyStudyMinutes: Int?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface GoalDao {
    @Query("SELECT * FROM goals ORDER BY id ASC")
    fun observeAll(): Flow<List<GoalEntity>>

    @Query("SELECT * FROM goals ORDER BY id ASC")
    suspend fun loadAll(): List<GoalEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: GoalEntity): Long

    @Update
    suspend fun update(entity: GoalEntity)

    @Query("DELETE FROM goals WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM goals")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<GoalEntity>)
}

class RoomGoalStore(
    private val database: MentorLoopDatabase,
) : GoalStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.goalDao()

    override val goals: Flow<List<Goal>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun create(goal: Goal): Goal {
        val id = dao.insert(goal.toEntity())
        return goal.copy(id = id)
    }

    override suspend fun update(goal: Goal) {
        dao.update(goal.toEntity())
    }

    override suspend fun delete(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun loadAll(): List<Goal> = dao.loadAll().map { it.toDomain() }

    override suspend fun replaceAll(goals: List<Goal>) {
        database.withTransaction {
            dao.deleteAll()
            if (goals.isNotEmpty()) {
                dao.insertAll(goals.map { it.toEntity() })
            }
        }
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun Goal.toEntity(): GoalEntity = GoalEntity(
    id = id,
    title = title,
    description = description,
    category = category,
    deadline = deadline.toString(),
    priority = priority.name,
    status = status.name,
    template = template?.name,
    subjects = subjects.joinToString(SUBJECT_SEPARATOR),
    dailyStudyMinutes = dailyStudyMinutes,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun GoalEntity.toDomain(): Goal = Goal(
    id = id,
    title = title,
    description = description,
    category = category,
    deadline = LocalDate.parse(deadline),
    priority = GoalPriority.entries.firstOrNull { it.name == priority } ?: GoalPriority.Medium,
    status = GoalStatus.entries.firstOrNull { it.name == status } ?: GoalStatus.Active,
    template = template?.let { name -> GoalTemplateKind.entries.firstOrNull { it.name == name } },
    subjects = if (subjects.isBlank()) {
        emptyList()
    } else {
        subjects.split(SUBJECT_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
    },
    dailyStudyMinutes = dailyStudyMinutes,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private const val SUBJECT_SEPARATOR = "\n"
