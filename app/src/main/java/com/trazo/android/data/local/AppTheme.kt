package com.trazo.android.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user chose for the look of the app. Dark unless they say otherwise. */
object ThemeChoice {
    const val DARK = "dark"
    const val LIGHT = "light"
    const val AUTO = "auto"

    /** What the picker offers, in its order. */
    val ALL = listOf(DARK, LIGHT, AUTO)

    /** Nothing saved, or anything unknown, is dark. */
    fun normalize(value: String?): String = value?.takeIf { it in ALL } ?: DARK

    fun isDark(choice: String, systemDark: Boolean): Boolean = when (normalize(choice)) {
        LIGHT -> false
        AUTO -> systemDark
        else -> true
    }
}

interface ThemeStore {
    fun choice(): String
    fun save(choice: String)
}

class SharedPreferencesThemeStore(context: Context) : ThemeStore {
    private val prefs = context.applicationContext.getSharedPreferences("theme", Context.MODE_PRIVATE)
    override fun choice(): String = ThemeChoice.normalize(prefs.getString(KEY, null))
    override fun save(choice: String) { prefs.edit().putString(KEY, ThemeChoice.normalize(choice)).apply() }
    private companion object { const val KEY = "choice" }
}

/** The chosen look, observable so the app changes as soon as it is picked. It belongs to the phone: signing out keeps it. */
class ThemeSettings(private val store: ThemeStore) {
    private val selected = MutableStateFlow(store.choice())
    val choice: StateFlow<String> = selected.asStateFlow()

    fun choose(choice: String) {
        val value = ThemeChoice.normalize(choice)
        store.save(value)
        selected.value = value
    }
}
