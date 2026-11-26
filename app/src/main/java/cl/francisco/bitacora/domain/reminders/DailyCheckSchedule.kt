package cl.francisco.bitacora.domain.reminders

import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * When the daily check runs and when it may post (SPEC §8). Computed in the phone's current zone
 * on every run, so daylight saving changes are covered.
 */
object DailyCheckSchedule {
    /** No notices after this time, even if the check runs late. */
    val LATEST_NOTICE_TIME: LocalTime = LocalTime.of(22, 0)

    /** Notices go out between the configured time and 22:00. */
    fun isOpen(now: LocalTime, notifyTime: LocalTime): Boolean =
        !now.isBefore(notifyTime) && !now.isAfter(LATEST_NOTICE_TIME)

    /** Next occurrence of [notifyTime] strictly after [now]. */
    fun nextRun(now: ZonedDateTime, notifyTime: LocalTime): ZonedDateTime {
        val today = ZonedDateTime.of(now.toLocalDate(), notifyTime, now.zone)
        return if (today.isAfter(now)) today else ZonedDateTime.of(now.toLocalDate().plusDays(1), notifyTime, now.zone)
    }

    fun delayUntilNext(now: ZonedDateTime, notifyTime: LocalTime): Duration = Duration.between(now, nextRun(now, notifyTime))
}
