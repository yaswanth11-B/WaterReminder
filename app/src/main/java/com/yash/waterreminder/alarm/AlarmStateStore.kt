package com.yash.waterreminder.alarm

import android.content.Context

object AlarmStateStore {
    private const val PREFS = "reminder_alarm_state"
    private const val KEY_TIME = "next_alarm_epoch"
    private const val KEY_EVENTS = "events"

    fun setNext(context: Context, time: Long) {
        val preferences = prefs(context)
        synchronized(preferences) { preferences.edit().putLong(KEY_TIME, time).apply() }
        recordEvent(context, "Alarm scheduled for $time")
    }

    fun clear(context: Context, event: String? = null) {
        val preferences = prefs(context)
        synchronized(preferences) { preferences.edit().remove(KEY_TIME).apply() }
        event?.let { recordEvent(context, it) }
    }

    fun clearIfNextMatches(context: Context, deliveredTime: Long, event: String? = null) {
        val preferences = prefs(context)
        val cleared = synchronized(preferences) {
            if (preferences.getLong(KEY_TIME, -1L) == deliveredTime) {
                preferences.edit().remove(KEY_TIME).apply()
                true
            } else false
        }
        if (cleared) event?.let { recordEvent(context, it) }
    }

    fun next(context: Context): Long? = prefs(context).getLong(KEY_TIME, -1L).takeIf { it > 0L }

    fun recordEvent(context: Context, event: String) {
        val now = System.currentTimeMillis()
        val current = prefs(context).getString(KEY_EVENTS, "").orEmpty().lines().filter(String::isNotBlank)
        val updated = (current + "$now|$event").takeLast(20).joinToString("\n")
        prefs(context).edit().putString(KEY_EVENTS, updated).apply()
    }

    fun recentEvents(context: Context): List<String> = prefs(context).getString(KEY_EVENTS, "").orEmpty()
        .lines().filter(String::isNotBlank).mapNotNull { line ->
            val split = line.indexOf('|')
            if (split < 0) null else "${line.substring(0, split)} · ${line.substring(split + 1)}"
        }.asReversed()

    fun clearEvents(context: Context) { prefs(context).edit().remove(KEY_EVENTS).apply() }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
