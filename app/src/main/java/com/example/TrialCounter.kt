package com.example

import android.content.Context

object TrialCounter {
    private const val PREFS_NAME = "trial_state"
    private const val KEY_COUNT = "message_count"
    private const val KEY_VERSION = "last_version"
    const val MAX_MESSAGES = 20

    fun checkVersionAndReset(context: Context, currentVersion: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedVersion = prefs.getString(KEY_VERSION, null)
        if (storedVersion != currentVersion) {
            prefs.edit()
                .putInt(KEY_COUNT, 0)
                .putString(KEY_VERSION, currentVersion)
                .apply()
        }
    }

    fun getCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_COUNT, 0)
    }

    fun increment(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_COUNT, 0) + 1
        prefs.edit().putInt(KEY_COUNT, count).apply()
        return count
    }

    fun isExpired(context: Context): Boolean = getCount(context) >= MAX_MESSAGES
}
