package io.github.waydefu.nyxel.core

/** Result of any operation that can fail in a way the user must be told about (docs/ARCHITECTURE.md §5). */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val failure: Failure) : Outcome<Nothing>
}

/** [detail] is already redacted and goes to the log only; the user sees the text for [kind]. */
data class Failure(val kind: FailureKind, val detail: String?, val retryable: Boolean)

enum class FailureKind {
    NETWORK, LOGIN_REQUIRED, GEO_BLOCKED, UNAVAILABLE, UNSUPPORTED_SITE, DRM_PROTECTED, FORMAT_GONE,
    RATE_LIMITED, STORAGE_FULL, STORAGE_DENIED, POSTPROCESS_FAILED, ENGINE_OUTDATED, ENGINE_BROKEN, UNKNOWN,
    /** The site refuses or cannot be read, and a newer yt-dlp did not help (or there is none). */
    SITE_FAILED,
}
