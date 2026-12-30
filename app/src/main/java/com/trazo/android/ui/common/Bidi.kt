package com.trazo.android.ui.common

/**
 * Keeps a piece of text (a name, a date, a figure with its unit) in its own direction inside a line written the other way:
 * without it, Arabic shows "kg 68,400" and mixes a date with the exercise next to it.
 */
fun isolate(text: String): String = "\u2068$text\u2069"
