package at.taxikasse.app

import android.content.Context
import java.io.File

/**
 * Speichert alle Einträge als Datei im privaten App-Speicher.
 * Jede Eingabe wird sofort geschrieben: zuerst in eine Zwischendatei, dann umbenannt.
 * So ist die Datei nie halb geschrieben, auch wenn die App mitten im Speichern beendet wird.
 * Die vorige Version bleibt als Reserve (.bak) erhalten.
 */
object Storage {
    private const val NAME = "taxikasse.json"
    private val lock = Any()

    fun read(c: Context): String {
        synchronized(lock) {
            val dir = c.filesDir
            for (name in listOf(NAME, "$NAME.bak")) {
                val f = File(dir, name)
                try {
                    if (f.exists()) {
                        val t = f.readText(Charsets.UTF_8)
                        if (t.isNotBlank()) return t
                    }
                } catch (_: Exception) { }
            }
            return ""
        }
    }

    fun write(c: Context, json: String) {
        if (json.isBlank()) return
        synchronized(lock) {
            val dir = c.filesDir
            val main = File(dir, NAME)
            val tmp = File(dir, "$NAME.tmp")
            val bak = File(dir, "$NAME.bak")
            tmp.writeText(json, Charsets.UTF_8)
            if (main.exists()) {
                try { main.copyTo(bak, overwrite = true) } catch (_: Exception) { }
            }
            if (!tmp.renameTo(main)) {
                main.writeText(json, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
