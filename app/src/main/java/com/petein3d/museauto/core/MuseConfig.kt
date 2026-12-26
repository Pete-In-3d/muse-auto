package com.petein3d.museauto.core

import android.content.Context

object MuseConfig {
    private const val PREFS_NAME = "muse_auto_prefs"
    private const val KEY_SELECTED_AGENT = "selected_agent"
    private const val KEY_AUTO_ROUTE_SCO = "auto_route_sco"

    private fun voiceKey(agent: AiAgent) = "custom_voice_labels_${agent.id}"
    private fun hangupKey(agent: AiAgent) = "custom_hangup_labels_${agent.id}"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedAgent(context: Context): AiAgent =
        AiAgent.fromId(prefs(context).getString(KEY_SELECTED_AGENT, AiAgent.MUSE.id))

    fun setSelectedAgent(context: Context, agent: AiAgent) {
        prefs(context).edit().putString(KEY_SELECTED_AGENT, agent.id).apply()
    }

    fun getCustomVoiceLabels(context: Context, agent: AiAgent): List<String> =
        parseCsv(getCustomVoiceLabelsRaw(context, agent))

    fun getCustomVoiceLabelsRaw(context: Context, agent: AiAgent): String =
        prefs(context).getString(voiceKey(agent), "").orEmpty()

    fun setCustomVoiceLabels(context: Context, agent: AiAgent, csv: String) {
        prefs(context).edit().putString(voiceKey(agent), csv.trim()).apply()
    }

    fun getCustomHangupLabels(context: Context, agent: AiAgent): List<String> =
        parseCsv(getCustomHangupLabelsRaw(context, agent))

    fun getCustomHangupLabelsRaw(context: Context, agent: AiAgent): String =
        prefs(context).getString(hangupKey(agent), "").orEmpty()

    fun setCustomHangupLabels(context: Context, agent: AiAgent, csv: String) {
        prefs(context).edit().putString(hangupKey(agent), csv.trim()).apply()
    }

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
