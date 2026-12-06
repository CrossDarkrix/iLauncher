package com.crossdarkrix.ioshome.cast

import java.util.Locale

/**
 * Minimal two-language UI helper: English when the system
 * language is English, Japanese otherwise. Only user-facing
 * strings go through here; diagnostic log lines stay as they
 * are written.
 */
object L10n {
    val en: Boolean = Locale.getDefault().language == "en"
    fun t(ja: String, enText: String): String = if (en) enText else ja
}
