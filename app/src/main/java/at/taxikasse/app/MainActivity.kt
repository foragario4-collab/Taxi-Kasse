package at.taxikasse.app

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import org.json.JSONObject

/**
 * Die Taxi-Kasse läuft als Seite (assets/index.html) in einem WebView, komplett offline.
 * Die Seite spricht über "TaxiNative" mit der App: Speichern als Datei, Sicherungskopie,
 * Farbe der Statusleiste und Updates.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        /** Feste Adresse der Seite, damit der Speicher des WebViews immer derselbe bleibt. */
        private const val BASE = "https://app.taxikasse.local/"
    }

    private lateinit var web: WebView
    private var pageReady = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingExport: String? = null

    private val prefs by lazy { getSharedPreferences("taxikasse", MODE_PRIVATE) }

    private val updListener: () -> Unit = { pushUpdate() }

    /** Datei auswählen (Sicherungskopie einspielen). */
    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val cb = fileCallback
        fileCallback = null
        cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data))
    }

    /** Speicherort wählen (Sicherungskopie erstellen). */
    private val createDoc = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = pendingExport
        pendingExport = null
        if (uri == null || json == null) {
            jsStatus("Sicherung abgebrochen", false)
        } else {
            try {
                val out = contentResolver.openOutputStream(uri) ?: throw IllegalStateException("kein Zugriff")
                out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                jsStatus("Sicherung gespeichert", false)
            } catch (e: Exception) {
                jsStatus("Sicherung konnte nicht gespeichert werden", true)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        applyBars(prefs.getBoolean("dark", systemDark()))
        setContentView(web)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.textZoom = 100
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        s.displayZoomControls = false
        web.isVerticalScrollBarEnabled = false
        web.isHorizontalScrollBarEnabled = false
        web.overScrollMode = View.OVER_SCROLL_NEVER
        web.addJavascriptInterface(Bridge(), "TaxiNative")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return true
                if (url.toString().startsWith(BASE)) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, url)) } catch (_: Exception) { }
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                pageReady = true
                pushUpdate()
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                return try {
                    pickFile.launch(i)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!pageReady) {
                    finish()
                    return
                }
                // Zuerst ein offenes Fenster (z. B. Einstellungen) schließen, sonst die App verlassen
                web.evaluateJavascript("(window.taxiBack&&window.taxiBack())?1:0") { r ->
                    if (r != "1") {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })

        val html = assets.open("index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        web.loadDataWithBaseURL(BASE, html, "text/html", "UTF-8", null)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        Updater.listen(updListener)
        if (Updater.shouldAutoCheck(this)) Updater.check(this, true)
        pushUpdate()
    }

    override fun onPause() {
        Updater.unlisten(updListener)
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        web.removeJavascriptInterface("TaxiNative")
        web.destroy()
        super.onDestroy()
    }

    // ---------- Verbindung zur Seite ----------

    inner class Bridge {
        /** Gespeicherte Einträge (JSON) oder leer. */
        @JavascriptInterface
        fun load(): String = try { Storage.read(applicationContext) } catch (e: Exception) { "" }

        /** Speichert alle Einträge sofort als Datei. */
        @JavascriptInterface
        fun save(json: String?): Boolean = try {
            if (json != null) Storage.write(applicationContext, json)
            true
        } catch (e: Exception) {
            false
        }

        /** Hell/Dunkel: Statusleiste und Hintergrund mitfärben. */
        @JavascriptInterface
        fun setDark(dark: Boolean) {
            runOnUiThread {
                prefs.edit().putBoolean("dark", dark).apply()
                applyBars(dark)
            }
        }

        /** Sicherungskopie: Android fragt, wo die Datei hin soll. */
        @JavascriptInterface
        fun exportBackup(json: String?, name: String?) {
            runOnUiThread {
                if (json == null) return@runOnUiThread
                pendingExport = json
                try {
                    createDoc.launch(name ?: "taxi-kasse-sicherung.json")
                } catch (e: Exception) {
                    pendingExport = null
                    jsStatus("Sicherung konnte nicht gespeichert werden", true)
                }
            }
        }

        @JavascriptInterface
        fun updateState(): String = Updater.stateJson()

        @JavascriptInterface
        fun updateAction() {
            runOnUiThread { onUpdateAction() }
        }
    }

    private fun pushUpdate() {
        if (!pageReady) return
        web.evaluateJavascript("window.taxiUpdate&&window.taxiUpdate(${Updater.stateJson()})", null)
    }

    private fun jsStatus(msg: String, warn: Boolean) {
        if (!pageReady) return
        web.evaluateJavascript("window.__taxiStatus&&window.__taxiStatus(${JSONObject.quote(msg)},$warn)", null)
    }

    // ---------- App-Update ----------

    private fun onUpdateAction() {
        when (val s = Updater.state) {
            is Updater.State.Available -> Updater.download(this, s.r)
            is Updater.State.Ready -> {
                if (!s.file.exists()) {
                    Updater.download(this, s.r)
                    return
                }
                if (!Updater.canInstall(this)) {
                    Toast.makeText(this, "Erlaube „Apps installieren“ für Taxi-Kasse und tippe dann nochmal auf Installieren.", Toast.LENGTH_LONG).show()
                    try {
                        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                    } catch (_: Exception) { }
                    return
                }
                try {
                    Updater.install(this, s.file)
                } catch (e: Exception) {
                    Toast.makeText(this, "Installation konnte nicht geöffnet werden.", Toast.LENGTH_LONG).show()
                }
            }
            is Updater.State.Downloading, is Updater.State.Checking -> { }
            else -> Updater.check(this, false)
        }
    }

    // ---------- Farben ----------

    private fun systemDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun applyBars(dark: Boolean) {
        val bg = if (dark) Color.parseColor("#14191C") else Color.parseColor("#EEF0EC")
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.setBackgroundColor(bg)
        web.setBackgroundColor(bg)
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.isAppearanceLightStatusBars = !dark
        c.isAppearanceLightNavigationBars = !dark
    }
}
