package emirkuljanin.one.ring.core.domain.model

/** In the order of upstream's stage codes: 1 deep, 2 light, 3 REM, 4 awake (docs/data-model.md → Stage codes). */
enum class SleepStage {
    Deep,
    Light,
    Rem,
    Awake,
    ;

    companion object {
        /** `null` for any other code: that stretch has no usable stage. */
        fun fromCode(code: Int): SleepStage? = entries.getOrNull(code - 1)
    }
}

/** A night's stages on a true time axis: epoch `i` starts at [startUnixS] + [EPOCH_S] · i. */
data class Hypnogram(
    val startUnixS: Long,
    /** One entry per 30 s. `null` = no usable stage. */
    val epochs: List<SleepStage?>,
) {
    val durationS: Long get() = epochs.size * EPOCH_S

    /** Consecutive epochs with the same stage, joined. Stretches without a stage are left out. */
    fun runs(): List<StageRun> = buildList {
        var from = 0
        for (i in 1..epochs.size) {
            if (i < epochs.size && epochs[i] == epochs[from]) continue
            epochs.getOrNull(from)?.let { add(StageRun(it, from * EPOCH_S, i * EPOCH_S)) }
            from = i
        }
    }

    companion object {
        const val EPOCH_S = 30L
    }
}

/** One uninterrupted stage, in seconds since the hypnogram's start. */
data class StageRun(
    val stage: SleepStage,
    val fromS: Long,
    val toS: Long,
)

/** Minutes per stage of one night (docs/data-model.md → Stage minutes). */
data class StageMinutes(
    val deep: Double,
    val light: Double,
    val rem: Double,
    val awake: Double,
    /** Time in bed without a usable stage. */
    val unknown: Double = 0.0,
) {
    /** Too low when the night isn't [isComplete]: don't show it as the time asleep then. */
    val asleep: Double get() = deep + light + rem

    val isComplete: Boolean get() = unknown == 0.0

    operator fun get(stage: SleepStage): Double = when (stage) {
        SleepStage.Deep -> deep
        SleepStage.Light -> light
        SleepStage.Rem -> rem
        SleepStage.Awake -> awake
    }

    /** Share of all staged time in bed, awake included, in % (docs/scores.md → Stage shares). */
    fun sharePct(stage: SleepStage): Double = this[stage] / (asleep + awake) * PERCENT

    companion object {
        private const val EPOCH_MIN = 0.5
        private const val PERCENT = 100.0

        /** `null` when no epoch has a usable stage. */
        fun fromEpochs(epochs: List<SleepStage?>): StageMinutes? =
            of { stage -> epochs.count { it == stage } * EPOCH_MIN }
                ?.copy(unknown = epochs.count { it == null } * EPOCH_MIN)

        /** The fallback when a night has only its stage shares. `null` when one is missing. */
        fun fromShares(sharesPct: Map<SleepStage, Double?>, inBedHours: Double?): StageMinutes? {
            val inBedMin = (inBedHours ?: return null) * MINUTES_PER_HOUR
            if (SleepStage.entries.any { sharesPct[it] == null }) return null
            return of { stage -> (sharesPct[stage] ?: 0.0) / PERCENT * inBedMin }
        }

        private fun of(minutes: (SleepStage) -> Double): StageMinutes? = StageMinutes(
            deep = minutes(SleepStage.Deep),
            light = minutes(SleepStage.Light),
            rem = minutes(SleepStage.Rem),
            awake = minutes(SleepStage.Awake),
        ).takeIf { it.asleep + it.awake > 0 }

        private const val MINUTES_PER_HOUR = 60
    }
}
