package com.ken.fittrack.api

import com.google.gson.JsonParser
import retrofit2.Response

/**
 * Pulls the backend's {"error": "..."} message out of a failed response,
 * so toasts can show e.g. 'A routine named "X" already exists' instead of
 * a bare HTTP code.
 */
object ApiError {
    fun message(resp: Response<*>): String {
        val body = resp.errorBody()?.string()
        if (body != null) {
            try {
                val obj = JsonParser.parseString(body).asJsonObject
                obj.get("error")?.let { return it.asString }
            } catch (_: Exception) {
                // Not JSON — fall through to the HTTP code.
            }
        }
        return "HTTP ${resp.code()}"
    }
}