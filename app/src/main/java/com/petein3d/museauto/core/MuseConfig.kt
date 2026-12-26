package com.petein3d.museauto.core

import android.content.Context

object MuseConfig {
    const val MUSE_PACKAGE = "com.facebook.aura"

    private const val PREFS_NAME = "muse_auto_prefs"
    private const val KEY_VOICE_LABELS = "custom_voice_labels"
    private const val KEY_HANGUP_LABELS = "custom_hangup_labels"
    private const val KEY_AUTO_ROUTE_SCO = "auto_route_sco"

    val DEFAULT_VOICE_LABELS = listOf(
        "voice",
        "talk",
        "call",
        "avatar",
        "live",
        "speak",
        "start voice",
        "voice mode",
        "microphone",
        "mic"
    )

    val DEFAULT_HANGUP_LABELS = listOf(
        "end",
        "hang up",
        "hangup",
        "disconnect",
        "leave",
        "stop call",
        "end call",
        "end voice",
        "close voice",
        "finish"
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getCustomVoiceLabels(context: Context): List<String> =
        parseCsv(prefs(context).getString(KEY_VOICE_LABELS, "").orEmpty())

    fun setCustomVoiceLabels(context: Context, csv: String) {
        prefs(context).edit().putString(KEY_VOICE_LABELS, csv.trim()).apply()
    }

    fun getCustomVoiceLabelsRaw(context: Context): String =
        prefs(context).getString(KEY_VOICE_LABELS, "").orEmpty()

    fun getCustomHangupLabels(context: Context): List<String> =
        parseCsv(prefs(context).getString(KEY_HANGUP_LABELS, "").orEmpty())

    fun setCustomHangupLabels(context: Context, csv: String) {
        prefs(context).edit().putString(KEY_HANGUP_LABELS, csv.trim()).apply()
    }

    fun getCustomHangupLabelsRaw(context: Context): String =
        prefs(context).getString(KEY_HANGUP_LABELS, "").orEmpty()

    fun isAutoRouteScoEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_ROUTE_SCO, true)

    fun setAutoRouteScoEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_ROUTE_SCO, enabled).apply()
    }

    fun parseCsv(raw: String): List<String> =
        raw.split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
}
