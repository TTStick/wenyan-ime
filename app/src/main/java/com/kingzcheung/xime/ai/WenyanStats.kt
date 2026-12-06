package com.kingzcheung.xime.ai

import android.content.Context
import com.kingzcheung.xime.settings.SettingsPreferences

/**
 * 只存在本机的成长记录：采纳了几次、学会了多少种说法、提醒过几次。
 *
 * 不上传、不联网。设置页拿它给用户看「你在慢慢变成你想说的样子」，
 * 这也是「潜移默化」里唯一能被看见的那一半。
 */
object WenyanStats {
    private const val KEY_ACCEPTED = "wenyan_stats_accepted"
    private const val KEY_REWRITTEN = "wenyan_stats_rewritten"
    private const val KEY_LEARNED = "wenyan_stats_learned"
    private const val KEY_NUDGE_SHOWN = "wenyan_stats_nudge_shown"
    private const val KEY_NUDGE_ACCEPTED = "wenyan_stats_nudge_accepted"
    private const val KEY_FIRST_DAY = "wenyan_stats_first_day"

    data class Summary(
        val accepted: Int,
        val rewritten: Int,
        val learned: Int,
        val nudgeShown: Int,
        val nudgeAccepted: Int,
        val days: Int,
    )

    /** 采纳了一条建议。rewritten 表示它是整句改写（含提醒）。 */
    fun accepted(context: Context, rewritten: Boolean) {
        val p = SettingsPreferences.getPrefsPublic(context)
        val e = p.edit().putInt(KEY_ACCEPTED, p.getInt(KEY_ACCEPTED, 0) + 1)
        if (rewritten) e.putInt(KEY_REWRITTEN, p.getInt(KEY_REWRITTEN, 0) + 1)
        e.apply()
        touchDay(context)
    }

    fun learned(context: Context) {
        val p = SettingsPreferences.getPrefsPublic(context)
        p.edit().putInt(KEY_LEARNED, p.getInt(KEY_LEARNED, 0) + 1).apply()
    }

    fun nudgeShown(context: Context) {
        val p = SettingsPreferences.getPrefsPublic(context)
        p.edit().putInt(KEY_NUDGE_SHOWN, p.getInt(KEY_NUDGE_SHOWN, 0) + 1).apply()
    }

    fun nudgeAccepted(context: Context) {
        val p = SettingsPreferences.getPrefsPublic(context)
        p.edit().putInt(KEY_NUDGE_ACCEPTED, p.getInt(KEY_NUDGE_ACCEPTED, 0) + 1).apply()
    }

    fun summary(context: Context): Summary {
        val p = SettingsPreferences.getPrefsPublic(context)
        val first = p.getLong(KEY_FIRST_DAY, 0L)
        val days = if (first <= 0L) 0 else {
            ((System.currentTimeMillis() - first) / 86_400_000L).toInt() + 1
        }
        return Summary(
            accepted = p.getInt(KEY_ACCEPTED, 0),
            rewritten = p.getInt(KEY_REWRITTEN, 0),
            learned = p.getInt(KEY_LEARNED, 0),
            nudgeShown = p.getInt(KEY_NUDGE_SHOWN, 0),
            nudgeAccepted = p.getInt(KEY_NUDGE_ACCEPTED, 0),
            days = days,
        )
    }

    fun clear(context: Context) {
        SettingsPreferences.getPrefsPublic(context).edit()
            .remove(KEY_ACCEPTED).remove(KEY_REWRITTEN).remove(KEY_LEARNED)
            .remove(KEY_NUDGE_SHOWN).remove(KEY_NUDGE_ACCEPTED).remove(KEY_FIRST_DAY).apply()
    }

    private fun touchDay(context: Context) {
        val p = SettingsPreferences.getPrefsPublic(context)
        if (p.getLong(KEY_FIRST_DAY, 0L) <= 0L) {
            p.edit().putLong(KEY_FIRST_DAY, System.currentTimeMillis()).apply()
        }
    }
}
