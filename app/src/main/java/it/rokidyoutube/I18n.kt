package it.rokidyoutube

import java.util.Locale

/**
 * The app speaks English and Italian. Each string sits next to the code that uses it, as
 * tr("English", "Italiano"): no resource lookup, so the menu logic stays testable without
 * Android, and switching language takes effect on the next redraw.
 */
object I18n {
    /** 0 = follow the system language, 1 = English, 2 = Italian (setting "Language"). */
    var choice = 0
    var systemItalian = Locale.getDefault().language == "it"
    val italian get() = when (choice) {
        1 -> false
        2 -> true
        else -> systemItalian
    }
}

fun tr(en: String, ita: String) = if (I18n.italian) ita else en
