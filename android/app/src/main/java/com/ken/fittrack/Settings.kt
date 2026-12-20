package com.ken.fittrack

import android.content.Context

/**
 * In-app configuration persisted in SharedPreferences.
 *
 * Holds the backend URL the app talks to ([Net.baseUrl]); editable from the
 * app itself via Dashboard → gear icon → "Backend URL". Also loads the saved
 * URL at startup (see [FitTrackApp]) so the choice survives restarts and
 * applies to the home-screen widget too.
 */
object Settings {

    private const val PREFS_NAME = "fittrack"
    private const val KEY_BASE_URL = "backend_base_url"

    /**
     * Normalize a user-typed backend URL into something Retrofit accepts:
     * trim whitespace, prepend `http://` when no scheme was given, and make
     * sure it ends with `/` (Retrofit rejects base URLs without one).
     * Empty input falls back to [Net.DEFAULT_BASE_URL].
     */
    fun normalizeBaseUrl(raw: String): String {
        var url = raw.trim()
        if (url.isEmpty()) return Net.DEFAULT_BASE_URL
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://$url"
        }
        if (!url.endsWith("/")) url += "/"
        return url
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Apply the saved backend URL at startup; no-op when nothing was saved. */
    fun load(context: Context) {
        val saved = prefs(context).getString(KEY_BASE_URL, null) ?: return
        Net.setBaseUrl(saved)
    }

    /** Persist [url] and point the app at it immediately. */
    fun save(context: Context, url: String) {
        val normalized = normalizeBaseUrl(url)
        prefs(context).edit().putString(KEY_BASE_URL, normalized).apply()
        Net.setBaseUrl(normalized)
    }

    /** Forget the saved URL and revert to [Net.DEFAULT_BASE_URL]. */
    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_BASE_URL).apply()
        Net.setBaseUrl(Net.DEFAULT_BASE_URL)
    }
}