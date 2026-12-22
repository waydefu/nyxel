package io.github.waydefu.nyxel.ui

import androidx.annotation.StringRes
import io.github.waydefu.nyxel.core.FailureKind

/** Shared by notifications and the list. No `else`: a new FailureKind does not compile until it has text. */
@StringRes
fun FailureKind.messageRes(): Int = when (this) {
    FailureKind.NETWORK -> R.string.failure_network
    FailureKind.LOGIN_REQUIRED -> R.string.failure_login_required
    FailureKind.GEO_BLOCKED -> R.string.failure_geo_blocked
    FailureKind.UNAVAILABLE -> R.string.failure_unavailable
    FailureKind.UNSUPPORTED_SITE -> R.string.failure_unsupported_site
    FailureKind.DRM_PROTECTED -> R.string.failure_drm_protected
    FailureKind.FORMAT_GONE -> R.string.failure_format_gone
    FailureKind.RATE_LIMITED -> R.string.failure_rate_limited
    FailureKind.STORAGE_FULL -> R.string.failure_storage_full
    FailureKind.STORAGE_DENIED -> R.string.failure_storage_denied
    FailureKind.POSTPROCESS_FAILED -> R.string.failure_postprocess_failed
    FailureKind.ENGINE_OUTDATED -> R.string.failure_engine_outdated
    FailureKind.ENGINE_BROKEN -> R.string.failure_engine_broken
    FailureKind.UNKNOWN -> R.string.failure_unknown
    FailureKind.SITE_FAILED -> R.string.failure_site_failed
}
