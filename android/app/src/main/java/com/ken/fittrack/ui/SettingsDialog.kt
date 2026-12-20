package com.ken.fittrack.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.ken.fittrack.Net
import com.ken.fittrack.R
import com.ken.fittrack.Settings
import com.ken.fittrack.api.FitTrackApi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * "Backend URL" dialog — Dashboard → gear icon.
 *
 * Lets Ken point the app at a different backend without rebuilding the APK:
 * edit the URL, optionally test it against the live API, then Save
 * (persisted via [Settings] and applied immediately by [Net.setBaseUrl]).
 *
 * Deliberately dependency-light: the verdict text is rendered inline instead
 * of via ApiError so this dialog stands on its own.
 */
object SettingsDialog {

    private const val PRESET_EMULATOR = "http://10.0.2.2:8000/"

    fun show(context: Context, onSaved: (() -> Unit)? = null) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_settings, null)
        val edit = view.findViewById<EditText>(R.id.editBaseUrl)
        val status = view.findViewById<TextView>(R.id.txtTestStatus)
        val main = Handler(Looper.getMainLooper())

        edit.setText(Net.baseUrl)
        edit.setSelection(edit.text.length)

        view.findViewById<TextView>(R.id.btnPresetDefault).setOnClickListener {
            edit.setText(Net.DEFAULT_BASE_URL)
            edit.setSelection(edit.text.length)
        }
        view.findViewById<TextView>(R.id.btnPresetEmulator).setOnClickListener {
            edit.setText(PRESET_EMULATOR)
            edit.setSelection(edit.text.length)
        }

        val dialog = AlertDialog.Builder(context)
            .setTitle("Backend URL")
            .setView(view)
            // Buttons are wired up after show() so Save/Test keep the dialog
            // open on invalid input instead of dismissing it.
            .setPositiveButton("Save", null)
            .setNeutralButton("Test connection", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.show()

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val url = edit.text.toString()
            if (url.isBlank()) {
                status.text = "Enter a URL first"
                return@setOnClickListener
            }
            Settings.save(context, url)
            Toast.makeText(context, "Backend set to ${Net.baseUrl}", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            onSaved?.invoke()
        }

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { btn ->
            val url = edit.text.toString()
            if (url.isBlank()) {
                status.text = "Enter a URL first"
                return@setOnClickListener
            }
            btn.isEnabled = false
            status.text = "Testing…"
            Thread {
                val result = runCatching { ping(url) }
                main.post {
                    btn.isEnabled = true
                    status.text = result.fold(
                        onSuccess = { it },
                        onFailure = { e -> "✗ ${e.javaClass.simpleName}: ${e.message ?: "request failed"}" }
                    )
                }
            }.start()
        }
    }

    /**
     * Hits the typed URL with a throwaway Retrofit client (so the test works
     * before saving) and returns a one-line verdict. `getBodyComp()` is the
     * cheapest endpoint — any HTTP response proves the server answered.
     */
    private fun ping(rawUrl: String): String {
        val api = Retrofit.Builder()
            .baseUrl(Settings.normalizeBaseUrl(rawUrl))
            .client(OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(FitTrackApi::class.java)

        val started = SystemClock.elapsedRealtime()
        val resp = runBlocking { api.getBodyComp() }
        val ms = SystemClock.elapsedRealtime() - started
        return if (resp.isSuccessful) {
            "✓ Server answered in ${ms} ms"
        } else {
            "✗ Reachable, but returned HTTP ${resp.code()}"
        }
    }
}