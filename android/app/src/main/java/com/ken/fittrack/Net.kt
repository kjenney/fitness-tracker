package com.ken.fittrack

import com.google.gson.GsonBuilder
import com.ken.fittrack.api.FitTrackApi
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Central network config.
 *
 * The backend URL defaults to [DEFAULT_BASE_URL] and can be changed from
 * inside the app (Dashboard → gear icon → "Backend URL"). The choice is
 * persisted by [Settings] and applied live by [setBaseUrl], which rebuilds
 * the Retrofit stack; [FitTrackApp] restores it at startup.
 *
 * Typical backends:
 *  - LAN: the server's LAN IP, e.g. http://192.168.0.100:8000/
 *  - Tailscale: http://<host>.tailnet.ts.net:8000/ (works off-network)
 *  - Emulator: http://10.0.2.2:8000/
 * The manifest sets usesCleartextTraffic=true so http:// works without TLS.
 */
object Net {

    /** Default backend (Tailscale). Works from the phone anywhere. */
    const val DEFAULT_BASE_URL: String = "http://diffuser.tail4f5ca.ts.net:8080/"

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Currently configured backend URL (always normalized). */
    @Volatile
    var baseUrl: String = DEFAULT_BASE_URL
        private set

    @Volatile
    private var currentApi: FitTrackApi = buildApi(DEFAULT_BASE_URL)

    /** Retrofit service bound to the current backend; rebuilt by [setBaseUrl]. */
    val api: FitTrackApi
        get() = currentApi

    /** Point all requests at [url] (normalized) and rebuild the client stack. */
    fun setBaseUrl(url: String) {
        val normalized = Settings.normalizeBaseUrl(url)
        baseUrl = normalized
        currentApi = buildApi(normalized)
    }

    private fun buildApi(url: String): FitTrackApi = Retrofit.Builder()
        .baseUrl(url)
        .client(client)
        // serializeNulls so cleared weight/reps (and brand-new-row ids) ship
        // as explicit nulls, like the web client does: DRF's routine update
        // treats a missing key as "keep the old value" but an explicit null
        // as "clear it".
        .addConverterFactory(GsonConverterFactory.create(GsonBuilder().serializeNulls().create()))
        .build()
        .create(FitTrackApi::class.java)
}