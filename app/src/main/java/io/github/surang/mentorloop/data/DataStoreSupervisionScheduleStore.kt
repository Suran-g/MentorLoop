package io.github.surang.mentorloop.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val Context.supervisionScheduleDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "supervision_schedule",
)

/**
 * Persists the daily supervision rhythm (check-in count, windows, midday toggle, quiet hours).
 * Missing or malformed values fall back to the documented defaults.
 */
class DataStoreSupervisionScheduleStore(context: Context) : SupervisionScheduleStore {
    private val appContext = context.applicationContext
    private val dataStore = appContext.supervisionScheduleDataStore

    override val schedule: Flow<SupervisionSchedule> = dataStore.data
        .catch { error ->
            if (error is IOException) {
                emit(emptyPreferences())
            } else {
                throw error
            }
        }
        .map { preferences -> preferences.toSupervisionSchedule() }

    override suspend fun save(schedule: SupervisionSchedule) {
        dataStore.edit { preferences ->
            preferences[Keys.CHECKINS_PER_DAY] = schedule.checkinsPerDay
                .coerceIn(
                    SupervisionSchedule.MIN_CHECKINS_PER_DAY,
                    SupervisionSchedule.MAX_CHECKINS_PER_DAY,
                )
            preferences[Keys.MORNING_START] = formatTime(schedule.morningWindow.start)
            preferences[Keys.MORNING_END] = formatTime(schedule.morningWindow.end)
            preferences[Keys.MIDDAY_ENABLED] = schedule.middayEnabled
            preferences[Keys.MIDDAY_START] = formatTime(schedule.middayWindow.start)
            preferences[Keys.MIDDAY_END] = formatTime(schedule.middayWindow.end)
            preferences[Keys.EVENING_START] = formatTime(schedule.eveningWindow.start)
            preferences[Keys.EVENING_END] = formatTime(schedule.eveningWindow.end)
            preferences[Keys.QUIET_START] = formatTime(schedule.quietHours.start)
            preferences[Keys.QUIET_END] = formatTime(schedule.quietHours.end)
            preferences[Keys.PAUSED] = schedule.paused
        }
    }

    override suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.clear()
        }
    }

    private fun Preferences.toSupervisionSchedule(): SupervisionSchedule {
        val defaults = SupervisionSchedule()
        return SupervisionSchedule(
            checkinsPerDay = this[Keys.CHECKINS_PER_DAY]
                ?.coerceIn(
                    SupervisionSchedule.MIN_CHECKINS_PER_DAY,
                    SupervisionSchedule.MAX_CHECKINS_PER_DAY,
                )
                ?: defaults.checkinsPerDay,
            morningWindow = CheckinWindow(
                start = parseTime(this[Keys.MORNING_START]) ?: defaults.morningWindow.start,
                end = parseTime(this[Keys.MORNING_END]) ?: defaults.morningWindow.end,
            ),
            middayWindow = CheckinWindow(
                start = parseTime(this[Keys.MIDDAY_START]) ?: defaults.middayWindow.start,
                end = parseTime(this[Keys.MIDDAY_END]) ?: defaults.middayWindow.end,
            ),
            eveningWindow = CheckinWindow(
                start = parseTime(this[Keys.EVENING_START]) ?: defaults.eveningWindow.start,
                end = parseTime(this[Keys.EVENING_END]) ?: defaults.eveningWindow.end,
            ),
            middayEnabled = this[Keys.MIDDAY_ENABLED] ?: defaults.middayEnabled,
            quietHours = QuietHours(
                start = parseTime(this[Keys.QUIET_START]) ?: defaults.quietHours.start,
                end = parseTime(this[Keys.QUIET_END]) ?: defaults.quietHours.end,
            ),
            paused = this[Keys.PAUSED] ?: defaults.paused,
        )
    }

    private fun parseTime(raw: String?): LocalTime? =
        raw?.let { runCatching { LocalTime.parse(it, TIME_FORMATTER) }.getOrNull() }

    private fun formatTime(time: LocalTime): String = time.format(TIME_FORMATTER)

    private object Keys {
        val CHECKINS_PER_DAY = intPreferencesKey("checkins_per_day")
        val MORNING_START = stringPreferencesKey("morning_start")
        val MORNING_END = stringPreferencesKey("morning_end")
        val MIDDAY_ENABLED = booleanPreferencesKey("midday_enabled")
        val MIDDAY_START = stringPreferencesKey("midday_start")
        val MIDDAY_END = stringPreferencesKey("midday_end")
        val EVENING_START = stringPreferencesKey("evening_start")
        val EVENING_END = stringPreferencesKey("evening_end")
        val QUIET_START = stringPreferencesKey("quiet_start")
        val QUIET_END = stringPreferencesKey("quiet_end")
        val PAUSED = booleanPreferencesKey("paused")
    }

    companion object {
        private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm")
    }
}
