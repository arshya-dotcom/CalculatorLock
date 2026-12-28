package com.calculator.guard

import android.content.Context

object Prefs {
    private const val NAME = "guard_prefs"
    private const val KEY_LOCKED = "locked"

    fun isLocked(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_LOCKED, true)

    fun setLocked(context: Context, locked: Boolean) {
        context.applicationContext
            .getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCKED, locked)
            .apply()
    }
}
