package io.github.surang.mentorloop.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import io.github.surang.mentorloop.domain.model.MentorPresetOrigin
import io.github.surang.mentorloop.domain.model.MentorPresets
import io.github.surang.mentorloop.domain.model.MentorProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val SINGLE_PROFILE_ID = 1

@Entity(tableName = "mentor_profile")
data class MentorProfileEntity(
    @PrimaryKey val id: Int = SINGLE_PROFILE_ID,
    val name: String,
    val relationship: String,
    val personality: String,
    val strictness: Int,
    val speakingStyle: String,
    val catchphrases: String,
    val bannedWords: String,
    val sampleMessages: String,
    val identityNote: String,
    val rawPromptOverride: String,
    val safetyBoundaries: String,
    val presetOrigin: String,
    val updatedAt: Long,
)

@Dao
interface MentorProfileDao {
    @Query("SELECT * FROM mentor_profile WHERE id = 1")
    fun observe(): Flow<MentorProfileEntity?>

    @Query("SELECT * FROM mentor_profile WHERE id = 1")
    suspend fun load(): MentorProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MentorProfileEntity)

    @Query("DELETE FROM mentor_profile")
    suspend fun deleteAll()
}

class RoomMentorProfileStore(
    database: MentorLoopDatabase,
) : MentorProfileStore {
    constructor(context: Context) : this(MentorLoopDatabase.get(context))

    private val dao = database.mentorProfileDao()

    override val profile: Flow<MentorProfile> = dao.observe().map { entity ->
        entity?.toDomain() ?: MentorPresets.strictCoach()
    }

    override suspend fun save(profile: MentorProfile) {
        dao.upsert(profile.toEntity())
    }

    override suspend fun clear() {
        dao.deleteAll()
    }
}

private fun MentorProfile.toEntity(): MentorProfileEntity = MentorProfileEntity(
    id = SINGLE_PROFILE_ID,
    name = name,
    relationship = relationship,
    personality = personality,
    strictness = strictness,
    speakingStyle = speakingStyle,
    catchphrases = catchphrases,
    bannedWords = bannedWords,
    sampleMessages = sampleMessages,
    identityNote = identityNote,
    rawPromptOverride = rawPromptOverride,
    safetyBoundaries = safetyBoundaries,
    presetOrigin = presetOrigin.id,
    updatedAt = updatedAt,
)

private fun MentorProfileEntity.toDomain(): MentorProfile = MentorProfile(
    name = name,
    relationship = relationship,
    personality = personality,
    strictness = strictness,
    speakingStyle = speakingStyle,
    catchphrases = catchphrases,
    bannedWords = bannedWords,
    sampleMessages = sampleMessages,
    identityNote = identityNote,
    rawPromptOverride = rawPromptOverride,
    safetyBoundaries = safetyBoundaries,
    presetOrigin = MentorPresetOrigin.fromId(presetOrigin),
    updatedAt = updatedAt,
)
