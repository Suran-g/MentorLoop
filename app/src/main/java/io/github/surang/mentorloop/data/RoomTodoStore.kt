package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.withTransaction
import io.github.surang.mentorloop.domain.model.RecurrenceRule
import io.github.surang.mentorloop.domain.model.RecurrenceType
import io.github.surang.mentorloop.domain.model.Todo
import io.github.surang.mentorloop.domain.model.TodoStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDateTime

@Entity(
    tableName = "todos",
    foreignKeys = [
        ForeignKey(
            entity = GoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("goalId")],
)
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val goalId: Long?,
    val title: String,
    val notes: String,
    val dueAt: String?,
    val recurrenceType: String,
    val customIntervalDays: Int,
    val estimatedMinutes: Int?,
    val status: String,
    val completedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos ORDER BY id ASC")
    fun observeAll(): Flow<List<TodoEntity>>

    @Query("SELECT * FROM todos ORDER BY id ASC")
    suspend fun loadAll(): List<TodoEntity>

    @Query("SELECT * FROM todos WHERE goalId = :goalId ORDER BY id ASC")
    suspend fun loadForGoal(goalId: Long): List<TodoEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TodoEntity): Long

    @Update
    suspend fun update(entity: TodoEntity)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM todos WHERE goalId = :goalId")
    suspend fun deleteByGoal(goalId: Long)

    @Query("DELETE FROM todos")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(entities: List<TodoEntity>)
}

class RoomTodoStore(
    private val database: MentorLoopDatabase,
) : TodoStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.todoDao()

    override val todos: Flow<List<Todo>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun create(todo: Todo): Todo {
        val id = dao.insert(todo.toEntity())
        return todo.copy(id = id)
    }

    override suspend fun update(todo: Todo) {
        dao.update(todo.toEntity())
    }

    override suspend fun delete(id: Long) {
        dao.deleteById(id)
    }

    override suspend fun deleteForGoal(goalId: Long) {
        dao.deleteByGoal(goalId)
    }

    override suspend fun loadAll(): List<Todo> = dao.loadAll().map { it.toDomain() }

    override suspend fun replaceAll(todos: List<Todo>) {
        database.withTransaction {
            dao.deleteAll()
            if (todos.isNotEmpty()) {
                dao.insertAll(todos.map { it.toEntity() })
            }
        }
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun Todo.toEntity(): TodoEntity = TodoEntity(
    id = id,
    goalId = goalId,
    title = title,
    notes = notes,
    dueAt = dueAt?.toString(),
    recurrenceType = recurrence.type.name,
    customIntervalDays = recurrence.customIntervalDays.coerceAtLeast(1),
    estimatedMinutes = estimatedMinutes,
    status = status.name,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun TodoEntity.toDomain(): Todo = Todo(
    id = id,
    goalId = goalId,
    title = title,
    notes = notes,
    dueAt = dueAt?.let { LocalDateTime.parse(it) },
    recurrence = RecurrenceRule(
        type = RecurrenceType.entries.firstOrNull { it.name == recurrenceType }
            ?: RecurrenceType.None,
        customIntervalDays = customIntervalDays.coerceAtLeast(1),
    ),
    estimatedMinutes = estimatedMinutes,
    status = TodoStatus.entries.firstOrNull { it.name == status } ?: TodoStatus.Open,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
