package io.github.surang.mentorloop.platform

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Injected time source so UI and domain logic can be driven deterministically in tests.
 */
interface AppClock {
    val zone: ZoneId
    fun now(): Instant
    fun localDate(): LocalDate = now().atZone(zone).toLocalDate()
    fun localDateTime(): LocalDateTime = LocalDateTime.ofInstant(now(), zone)
}

class SystemAppClock : AppClock {
    // Read the system zone on every access so timezone changes while the process is alive are
    // reflected in scheduling and rescheduling decisions.
    override val zone: ZoneId
        get() = ZoneId.systemDefault()

    override fun now(): Instant = Instant.now()
}
