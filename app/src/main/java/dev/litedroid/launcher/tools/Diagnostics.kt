package dev.litedroid.launcher.tools

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import dev.litedroid.launcher.tx
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Çökme ve donma kaydı. Bir sorun olduğunda sebebini görebilmek için:
 * - LiteDroid'in kendi çökmeleri (yakalanmamış hata) dosyaya yazılır;
 * - Android 11 ve üstünde sistemin tuttuğu "uygulama neden kapandı" kayıtları da okunur:
 *   donma (ANR), çökme, yetersiz bellek nedeniyle kapatılma.
 * Ayarlar → Hakkında'da ve telefon panelinin altında gösterilir.
 */
object Diagnostics {
    private const val TAG = "LiteDroidDiag"
    private const val FILE = "crashlog.json"
    private const val MAX = 20

    data class Issue(val time: Long, val kind: String, val detail: String)

    @Volatile
    private var installed = false

    /** Yakalanmamış hataları dosyaya yazar, sonra sistemin her zamanki davranışına bırakır. Birden çok çağrı zararsız. */
    @Synchronized
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(app, error, thread.name) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun record(context: Context, error: Throwable, thread: String) {
        val root = generateSequence(error) { it.cause }.last()
        val frames = (root.stackTrace.takeIf { it.isNotEmpty() } ?: error.stackTrace)
            .take(12).joinToString("\n") { "  at $it" }
        val detail = "${root.javaClass.simpleName}: ${root.message.orEmpty().take(300)} [$thread]\n$frames"
        val arr = read(context)
        arr.put(JSONObject().put("t", System.currentTimeMillis()).put("k", "crash").put("d", detail))
        val trimmed = JSONArray()
        for (i in maxOf(0, arr.length() - MAX) until arr.length()) trimmed.put(arr.get(i))
        File(context.filesDir, FILE).writeText(trimmed.toString())
    }

    private fun read(context: Context): JSONArray =
        runCatching { JSONArray(File(context.filesDir, FILE).readText()) }.getOrDefault(JSONArray())

    /** Son sorunlar, en yenisi başta: LiteDroid'in kendi kayıtları + sistemin kapanma kayıtları. */
    fun issues(context: Context, limit: Int = 10): List<Issue> {
        val own = read(context).let { a ->
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                Issue(o.optLong("t"), tx("Çökme", "Crash"), o.optString("d"))
            }
        }
        val system = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) systemExits(context) else emptyList()
        // Kendi kaydettiğimiz çökme sistemde de görünür: 10 sn içindeki eşini tekrar gösterme
        val merged = own + system.filterNot { s ->
            s.kind == tx("Çökme", "Crash") && own.any { kotlin.math.abs(it.time - s.time) < 10_000 }
        }
        return merged.sortedByDescending { it.time }.take(limit)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun systemExits(context: Context): List<Issue> = runCatching {
        val am = context.getSystemService(ActivityManager::class.java) ?: return emptyList()
        am.getHistoricalProcessExitReasons(context.packageName, 0, 20).mapNotNull { e ->
            val kind = when (e.reason) {
                ApplicationExitInfo.REASON_ANR -> tx("Donma (yanıt vermedi)", "Freeze (not responding)")
                ApplicationExitInfo.REASON_CRASH -> tx("Çökme", "Crash")
                ApplicationExitInfo.REASON_CRASH_NATIVE -> tx("Çökme (sistem kodu)", "Crash (native)")
                ApplicationExitInfo.REASON_LOW_MEMORY -> tx("Bellek yetersiz, kapatıldı", "Closed for low memory")
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> tx("Fazla kaynak kullandı", "Excessive resource use")
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> tx("Açılamadı", "Failed to start")
                else -> null
            } ?: return@mapNotNull null
            val process = e.processName.substringAfter(':', "")
            Issue(e.timestamp, kind, listOfNotNull(e.description, process.takeIf { it.isNotEmpty() }?.let { "süreç: $it" }).joinToString(" · "))
        }
    }.onFailure { Log.w(TAG, "exit reasons: ${it.message}") }.getOrDefault(emptyList())

    fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
    }

    fun formatTime(t: Long): String = SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(t))

    /** Telefon paneli için. */
    fun toJson(context: Context, limit: Int = 8): JSONArray = JSONArray(issues(context, limit).map {
        JSONObject().put("time", formatTime(it.time)).put("kind", it.kind).put("detail", it.detail.lineSequence().first().take(200))
    })
}
