package dev.litedroid.launcher.tools

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Ayar yedeği: profiller, PIN'ler, favoriler, sıralama, gizli uygulamalar, ebeveyn kuralları, avatarlar,
 * takımlar ve diğer tüm ayarlar tek bir JSON dosyası olarak alınır ve aynı ya da başka bir kutuya geri yüklenir.
 * Telefon panelinden (yetişkin PIN'iyle) kullanılır.
 *
 * Dahil olmayanlar: telefon eşleşmeleri (yeni kutuda yeniden eşleşilir), yanlış PIN sayacı, güncelleme ve
 * hava durumu önbelleği; çizimler, hikâyeler ve Wrapped arşivi gibi dosyalar (yalnızca ayarlar yedeklenir).
 */
object Backup {
    const val FORMAT = 1
    private val EXCLUDE = setOf(
        "litedroid_parent_phones", "litedroid_pinguard", "litedroid_update", "litedroid_weather",
    )

    private fun prefsDir(ctx: Context) = File(ctx.applicationInfo.dataDir, "shared_prefs")

    private fun names(ctx: Context): List<String> =
        prefsDir(ctx).listFiles()?.map { it.name }?.filter { it.endsWith(".xml") }?.map { it.removeSuffix(".xml") }
            ?.filter { it.startsWith("litedroid") && it !in EXCLUDE }?.sorted().orEmpty()

    fun export(ctx: Context): JSONObject {
        val files = JSONObject()
        for (name in names(ctx)) {
            val o = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                val e = when (v) {
                    is String -> JSONObject().put("t", "s").put("v", v)
                    is Boolean -> JSONObject().put("t", "b").put("v", v)
                    is Int -> JSONObject().put("t", "i").put("v", v)
                    is Long -> JSONObject().put("t", "l").put("v", v)
                    is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                    is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                    else -> null
                }
                if (e != null) o.put(k, e)
            }
            files.put(name, o)
        }
        val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
        return JSONObject()
            .put("format", FORMAT)
            .put("app", "LiteDroid")
            .put("version", version)
            .put("created", System.currentTimeMillis())
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("prefs", files)
    }

    /** Yedeği yazar. Yedekteki her ayar dosyası olduğu gibi yenisiyle değiştirilir. Hata metni ya da null döner. */
    fun restore(ctx: Context, data: JSONObject): String? {
        if (data.optString("app") != "LiteDroid" || data.optInt("format") != FORMAT) return "Bu bir LiteDroid yedeği değil"
        val files = data.optJSONObject("prefs") ?: return "Yedek boş"
        val keys = files.keys().asSequence().toList()
        if (keys.any { !it.startsWith("litedroid") || it in EXCLUDE || it.contains('/') }) return "Yedekte geçersiz bölüm var"
        for (name in keys) {
            val o = files.optJSONObject(name) ?: continue
            val ed = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            o.keys().forEach { k ->
                val e = o.optJSONObject(k) ?: return@forEach
                when (e.optString("t")) {
                    "s" -> ed.putString(k, e.optString("v"))
                    "b" -> ed.putBoolean(k, e.optBoolean("v"))
                    "i" -> ed.putInt(k, e.optInt("v"))
                    "l" -> ed.putLong(k, e.optLong("v"))
                    "f" -> ed.putFloat(k, e.optDouble("v").toFloat())
                    "set" -> ed.putStringSet(k, e.optJSONArray("v")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() } ?: emptySet())
                }
            }
            ed.commit()
        }
        return null
    }
}
