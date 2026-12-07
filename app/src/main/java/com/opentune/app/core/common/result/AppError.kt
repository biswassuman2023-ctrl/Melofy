package com.opentune.app.core.common.result

/**
 * Error categories the UI can react to. Extend only when a new category needs distinct handling.
 */
sealed interface AppError {
    /** No connectivity, timeout or other transport failure. */
    data object Network : AppError

    /** The requested item does not exist at its source. */
    data object NotFound : AppError

    /** Anything not covered above. [message] is for logging, not for display. */
    data class Unexpected(val message: String?) : AppError
}
