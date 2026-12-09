package com.maheshsharan.tel2what.ui.common

import androidx.annotation.StringRes
import com.maheshsharan.tel2what.R
import com.maheshsharan.tel2what.data.network.TelegramError
import com.maheshsharan.tel2what.data.network.TelegramException

/** The message users see for a failure, never the raw exception text. */
@StringRes
fun Throwable?.userMessage(): Int = when ((this as? TelegramException)?.error) {
    TelegramError.NOT_FOUND -> R.string.error_pack_not_found
    TelegramError.OFFLINE -> R.string.error_offline
    TelegramError.NETWORK -> R.string.error_network
    TelegramError.RATE_LIMITED -> R.string.error_rate_limited
    TelegramError.BOT_UNAVAILABLE -> R.string.error_service_unavailable
    TelegramError.UNEXPECTED, null -> R.string.error_generic
}
