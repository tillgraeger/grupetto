package com.spop.poverlay.workout

/**
 * One step of a resistance workout. Resistance is the Peloton 0–100 scale. The cadence range is
 * only shown to the rider as a target; Grupetto does not control cadence.
 */
data class WorkoutSegment(
    val durationSeconds: Int,
    val resistance: Int,
    val cadenceLow: Int? = null,
    val cadenceHigh: Int? = null,
) {
    /** "80–85 rpm", "90 rpm" or null when no cadence target was set. */
    val cadenceLabel: String?
        get() {
            val low = cadenceLow ?: cadenceHigh ?: return null
            val high = cadenceHigh ?: low
            return if (low == high) "$low rpm" else "${minOf(low, high)}–${maxOf(low, high)} rpm"
        }

    fun normalized() = copy(
        durationSeconds = durationSeconds.coerceIn(MIN_SECONDS, MAX_SECONDS),
        resistance = resistance.coerceIn(0, 100),
        cadenceLow = cadenceLow?.takeIf { it > 0 }?.coerceAtMost(MAX_CADENCE),
        cadenceHigh = cadenceHigh?.takeIf { it > 0 }?.coerceAtMost(MAX_CADENCE),
    )

    companion object {
        const val MIN_SECONDS = 10
        const val MAX_SECONDS = 4 * 60 * 60
        const val MAX_CADENCE = 200
    }
}

data class Workout(val id: String, val name: String, val segments: List<WorkoutSegment>) {
    val totalSeconds get() = segments.sumOf { it.durationSeconds }
}

/** Formats seconds as m:ss, or h:mm:ss from one hour. */
fun formatWorkoutTime(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val hours = s / 3600
    val minutes = (s % 3600) / 60
    val rest = s % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, rest) else "%d:%02d".format(minutes, rest)
}

/**
 * Plain-text storage so the format needs no Android classes and stays readable in a backup:
 * one workout per line, `id<TAB>name<TAB>segments`, segments separated by `|`, each segment
 * `seconds,resistance,cadenceLow,cadenceHigh` with empty fields for a missing cadence.
 */
object WorkoutCodec {
    fun encode(workouts: List<Workout>): String = workouts.joinToString("\n") { workout ->
        val segments = workout.segments.joinToString("|") {
            listOf(it.durationSeconds, it.resistance, it.cadenceLow ?: "", it.cadenceHigh ?: "").joinToString(",")
        }
        listOf(clean(workout.id), clean(workout.name), segments).joinToString("\t")
    }

    /** Lines that cannot be read are skipped rather than failing the whole list. */
    fun decode(text: String?): List<Workout> = text.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 3 || parts[0].isBlank()) return@mapNotNull null
        val segments = parts[2].split('|').mapNotNull(::decodeSegment)
        if (segments.isEmpty()) null else Workout(parts[0], parts[1].ifBlank { "Workout" }, segments)
    }.toList()

    private fun decodeSegment(text: String): WorkoutSegment? {
        val fields = text.split(',')
        if (fields.size != 4) return null
        val seconds = fields[0].toIntOrNull() ?: return null
        val resistance = fields[1].toIntOrNull() ?: return null
        return WorkoutSegment(seconds, resistance, fields[2].toIntOrNull(), fields[3].toIntOrNull()).normalized()
    }

    private fun clean(text: String) = text.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
}

/** A starting point the rider can edit or delete: an easy hour to ride while watching a show. */
val DefaultWorkouts = listOf(
    Workout(
        "default-60", "60 min · Watch a show", listOf(
            WorkoutSegment(10 * 60, 28, 80, 85),
            WorkoutSegment(15 * 60, 38, 85, 90),
            WorkoutSegment(10 * 60, 48, 80, 85),
            WorkoutSegment(5 * 60, 32, 85, 85),
            WorkoutSegment(10 * 60, 40, 90, 90),
            WorkoutSegment(5 * 60, 52, 80, 80),
            WorkoutSegment(5 * 60, 22, 75, 80),
        )
    )
)
