package cl.francisco.bitacora.domain.model

enum class IntervalUnit { DAYS, WEEKS, MONTHS, YEARS }

/** "Every [value] [unit]". Value and unit always travel together (SPEC §5.9). */
data class TimeInterval(val value: Int, val unit: IntervalUnit) {
    companion object {
        val VALID_RANGE = 1..999
    }
}

/**
 * How a task repeats: by time, by meter, or by both ("whichever comes first").
 * A task with neither does not repeat.
 */
data class Recurrence(
    val time: TimeInterval? = null,
    val meter: Long? = null,
) {
    val repeats: Boolean get() = time != null || meter != null

    companion object {
        val NONE = Recurrence()
    }
}
