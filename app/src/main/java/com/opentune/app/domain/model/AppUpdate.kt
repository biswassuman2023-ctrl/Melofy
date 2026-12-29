package com.opentune.app.domain.model

/** A newer Melofy than this one. [notes] are a few plain lines about what it brings; [size] is in bytes. */
data class AppUpdate(val version: String, val notes: List<String>, val size: Long)

/** How the last look for a newer version went. */
enum class UpdateCheck { NOT_YET, RUNNING, UP_TO_DATE, FAILED }

enum class UpdateProblem {
    CONNECTION,
    NO_SPACE,

    /** What arrived isn't whole, or isn't a newer Melofy signed by the same key. It was deleted. */
    DAMAGED,

    /** Android's installer couldn't be opened. */
    INSTALLER,
}

/** How far the known update has come on this phone. */
sealed interface UpdateStage {
    data object Offered : UpdateStage

    /** [part] is 0 to 1. */
    data class Downloading(val part: Float) : UpdateStage

    data object Ready : UpdateStage
    data class Failed(val problem: UpdateProblem) : UpdateStage
}

/** [update] is null while no newer version is known; [stage] only means something with one. */
data class UpdateState(
    val check: UpdateCheck = UpdateCheck.NOT_YET,
    val update: AppUpdate? = null,
    val stage: UpdateStage = UpdateStage.Offered,
)
