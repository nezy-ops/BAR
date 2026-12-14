package com.nezyops.bar.integration.error

import com.nezyops.bar.core.errors.BARLog

/**
 * Stage 2 error system (spec section 9).
 *
 * Every facade/repository/use-case operation returns [BARResult]: either a value or
 * a [BARFailure] carrying a stable code, a user-understandable message, and sanitized
 * technical detail for local diagnostics. Technical detail is single-lined and
 * length-capped so it can never leak notification content or secrets into logs/UI.
 */

enum class BARFailureCode {
    PERMISSION_REQUIRED,
    SHIZUKU_REQUIRED,
    SHIZUKU_NOT_RUNNING,
    UNSUPPORTED_OPERATION,
    UNSUPPORTED_DEVICE,
    NOT_AVAILABLE,
    DISABLED_BY_USER,
    CONFIGURATION_ERROR,
    DATABASE_ERROR,
    SERVICE_ERROR,
    MEDIA_ERROR,
    STATUS_BAR_ERROR,
    UNKNOWN_ERROR
}

data class BARFailure(
    val code: BARFailureCode,
    /** Frontend-ready message: says what happened and what the user can do next. */
    val userMessage: String,
    /** Sanitized detail for local diagnostics only. Never shown verbatim as a raw stack. */
    val technicalDetail: String? = null,
    val retryable: Boolean = false
) {
    override fun toString(): String =
        "BARFailure(code=$code, userMessage=${BARLog.sanitize(userMessage, 160)})"
}

/** Exception form for call sites that must throw; carries the same structured failure. */
class BARFailureException(val failure: BARFailure) : RuntimeException(failure.userMessage)

sealed interface BARResult<out T> {

    data class Success<T>(val value: T) : BARResult<T>

    data class Failure(val error: BARFailure) : BARResult<Nothing>

    val isSuccess: Boolean get() = this is Success<*>
    val isFailure: Boolean get() = this is Failure

    fun valueOrNull(): T? = (this as? Success<T>)?.value
    fun errorOrNull(): BARFailure? = (this as? Failure)?.error

    fun <R> map(transform: (T) -> R): BARResult<R> = when (this) {
        is Success -> Success(transform(value))
        is Failure -> this
    }
}

fun <T> barSuccess(value: T): BARResult<T> = BARResult.Success(value)
fun <T> barFailure(failure: BARFailure): BARResult<T> = BARResult.Failure(failure)
fun <T> barFailure(
    code: BARFailureCode,
    userMessage: String,
    technicalDetail: String? = null,
    retryable: Boolean = false
): BARResult<T> = BARResult.Failure(BARFailure(code, userMessage, technicalDetail, retryable))

/** Runs [block] and translates any thrown error into a structured [BARResult.Failure]. */
suspend fun <T> runCatchingBAR(
    contextLabel: String,
    block: suspend () -> T
): BARResult<T> = try {
    BARResult.Success(block())
} catch (t: Throwable) {
    BARResult.Failure(ErrorTranslator.fromThrowable(t, contextLabel))
}

/**
 * Pure translation from backend/technical errors to frontend failures.
 * Unit-tested without Android.
 */
object ErrorTranslator {

    fun sanitizeTechnicalDetail(detail: String?, maxLength: Int = 200): String? {
        if (detail.isNullOrBlank()) return null
        return BARLog.sanitize(detail, maxLength).ifBlank { null }
    }

    fun fromThrowable(throwable: Throwable, contextLabel: String): BARFailure {
        val detail = sanitizeTechnicalDetail(
            "${throwable.javaClass.simpleName}: ${throwable.message}"
        )
        return when {
            throwable is BARFailureException -> throwable.failure
            throwable is SecurityException -> BARFailure(
                code = BARFailureCode.PERMISSION_REQUIRED,
                userMessage = "Android denied this operation. BAR needs the related permission first — check the guidance in Permissions.",
                technicalDetail = detail
            )
            throwable is IllegalArgumentException -> BARFailure(
                code = BARFailureCode.CONFIGURATION_ERROR,
                userMessage = "That setting is not valid. Nothing was changed.",
                technicalDetail = detail
            )
            messageLooksLikeDatabaseError(throwable) -> BARFailure(
                code = BARFailureCode.DATABASE_ERROR,
                userMessage = "BAR could not read or save its local data. Your previous settings were kept where possible.",
                technicalDetail = detail,
                retryable = true
            )
            else -> BARFailure(
                code = BARFailureCode.UNKNOWN_ERROR,
                userMessage = "Something went wrong in BAR ($contextLabel). The rest of BAR keeps running; try again, or restart BAR services from Settings.",
                technicalDetail = detail,
                retryable = true
            )
        }
    }

    private fun messageLooksLikeDatabaseError(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 4) {
            val name = current.javaClass.name.lowercase()
            val message = current.message?.lowercase().orEmpty()
            if (name.contains("sqlite") || name.contains("room") ||
                message.contains("sqlite") || message.contains("database")
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    fun permissionRequired(whatFor: String, instructions: String): BARFailure = BARFailure(
        code = BARFailureCode.PERMISSION_REQUIRED,
        userMessage = "BAR needs permission for $whatFor. $instructions",
        retryable = false
    )

    fun shizukuRequired(): BARFailure = BARFailure(
        code = BARFailureCode.SHIZUKU_REQUIRED,
        userMessage = "This needs Shizuku permission. Tap Request Shizuku and approve BAR in the Shizuku prompt, then try again.",
        technicalDetail = "shizuku permission not granted"
    )

    fun shizukuNotRunning(): BARFailure = BARFailure(
        code = BARFailureCode.SHIZUKU_NOT_RUNNING,
        userMessage = "Shizuku server is not running, so BAR cannot do this yet. Start Shizuku (Shizuku app → Start via wireless debugging), then try again. BAR made no change.",
        technicalDetail = "shizuku binder dead",
        retryable = true
    )

    fun unsupportedOperation(what: String, reason: String): BARFailure = BARFailure(
        code = BARFailureCode.UNSUPPORTED_OPERATION,
        userMessage = "$what is not supported here. $reason"
    )

    fun notAvailable(what: String, reason: String): BARFailure = BARFailure(
        code = BARFailureCode.NOT_AVAILABLE,
        userMessage = "$what is not available right now. $reason",
        retryable = true
    )

    fun disabledByUser(what: String): BARFailure = BARFailure(
        code = BARFailureCode.DISABLED_BY_USER,
        userMessage = "$what is turned off in BAR settings. Turn it back on to use it."
    )

    fun configurationError(reason: String): BARFailure = BARFailure(
        code = BARFailureCode.CONFIGURATION_ERROR,
        userMessage = "That setting was not saved. $reason Nothing was changed.",
        technicalDetail = sanitizeTechnicalDetail(reason)
    )

    fun databaseError(technicalDetail: String?): BARFailure = BARFailure(
        code = BARFailureCode.DATABASE_ERROR,
        userMessage = "BAR could not read or save its local data. Your previous settings were kept where possible.",
        technicalDetail = sanitizeTechnicalDetail(technicalDetail),
        retryable = true
    )

    fun serviceError(what: String, technicalDetail: String? = null): BARFailure = BARFailure(
        code = BARFailureCode.SERVICE_ERROR,
        userMessage = "$what could not be completed because a BAR service is not running. Restart BAR services and try again.",
        technicalDetail = sanitizeTechnicalDetail(technicalDetail),
        retryable = true
    )

    fun mediaError(userMessage: String, technicalDetail: String? = null): BARFailure = BARFailure(
        code = BARFailureCode.MEDIA_ERROR,
        userMessage = userMessage,
        technicalDetail = sanitizeTechnicalDetail(technicalDetail),
        retryable = true
    )

    fun statusBarError(userMessage: String, technicalDetail: String? = null): BARFailure = BARFailure(
        code = BARFailureCode.STATUS_BAR_ERROR,
        userMessage = userMessage,
        technicalDetail = sanitizeTechnicalDetail(technicalDetail),
        retryable = true
    )

    fun unknown(what: String, technicalDetail: String? = null): BARFailure = BARFailure(
        code = BARFailureCode.UNKNOWN_ERROR,
        userMessage = "Something went wrong while trying to $what. The rest of BAR keeps running.",
        technicalDetail = sanitizeTechnicalDetail(technicalDetail),
        retryable = true
    )
}
