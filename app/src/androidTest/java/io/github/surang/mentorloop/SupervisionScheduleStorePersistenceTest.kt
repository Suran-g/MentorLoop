package io.github.surang.mentorloop

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.surang.mentorloop.data.DataStoreSupervisionScheduleStore
import io.github.surang.mentorloop.domain.model.CheckinWindow
import io.github.surang.mentorloop.domain.model.QuietHours
import io.github.surang.mentorloop.domain.model.SupervisionSchedule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class SupervisionScheduleStorePersistenceTest {
    @Test
    fun dataStoreDefaultsPersistCustomScheduleAndSurviveRecreation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = DataStoreSupervisionScheduleStore(context)
        val original = store.schedule.first()
        assertEquals(SupervisionSchedule(), original)
        try {
            val custom = SupervisionSchedule(
                checkinsPerDay = 3,
                morningWindow = CheckinWindow(LocalTime.of(7, 45), LocalTime.of(9, 15)),
                middayWindow = CheckinWindow(LocalTime.of(12, 45), LocalTime.of(13, 45)),
                eveningWindow = CheckinWindow(LocalTime.of(20, 45), LocalTime.of(22, 15)),
                middayEnabled = true,
                quietHours = QuietHours(LocalTime.of(22, 30), LocalTime.of(7, 15)),
                paused = true,
            )
            store.save(custom)

            val recreated = DataStoreSupervisionScheduleStore(context)
            assertEquals(custom, recreated.schedule.first())
            val dataFile = File(context.filesDir, "datastore/supervision_schedule.preferences_pb")
            assertTrue(dataFile.exists())
        } finally {
            store.save(original)
        }
        assertEquals(SupervisionSchedule(), DataStoreSupervisionScheduleStore(context).schedule.first())
    }
}
