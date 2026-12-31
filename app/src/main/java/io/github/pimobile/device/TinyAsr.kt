package io.github.pimobile.device

import android.content.Context
import android.os.Build
import com.imgndragon.tinyasr.TinyAsrModels
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream

/** One tinyasr model pack: a .tzf file that recognizes a group of languages. */
data class TinyAsrPack(
    val file: String,
    val title: String,
    val languages: List<String>,
    val sizeMb: Float,
)

/**
 * On-device dictation with tinyasr (https://github.com/dkaraush/tinyasr).
 * The engine (libtinyasr.so) is bundled in app/libs/tinyasr-android-release.aar; the
 * models are downloaded from Hugging Face on first use and kept in filesDir/tinyasr/models.
 */
object TinyAsr {
    const val VAD_FILE = "silero_vad.onnx"
    const val PARA_FILE = "tinypar.tpar"
    private const val BASE = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/"

    val packs: List<TinyAsrPack> = listOf(
        TinyAsrPack("en-es-it-pt.tzf", "English · Spanish · Italian · Portuguese", listOf("en", "es", "it", "pt"), 32f),
        TinyAsrPack("en-ru-uk.tzf", "English · Russian · Ukrainian", listOf("en", "ru", "uk"), 33f),
        TinyAsrPack("fr-de.tzf", "French · German", listOf("fr", "de"), 32f),
        TinyAsrPack("ar.tzf", "Arabic", listOf("ar"), 31f),
        TinyAsrPack("zh.tzf", "Chinese", listOf("zh"), 37f),
        TinyAsrPack("hi-mr-ur.tzf", "Hindi · Marathi · Urdu", listOf("hi", "mr", "ur"), 32f),
        TinyAsrPack("id-ms.tzf", "Indonesian · Malay", listOf("id", "ms"), 31f),
        TinyAsrPack("tr-az.tzf", "Turkish · Azerbaijani", listOf("tr", "az"), 31f),
        TinyAsrPack("pl-cs-sk.tzf", "Polish · Czech · Slovak", listOf("pl", "cs", "sk"), 32f),
        TinyAsrPack("bg-sr-hr-bs-sl-mk.tzf", "Bulgarian · Serbian · Croatian · Bosnian · Slovenian · Macedonian", listOf("bg", "sr", "hr", "bs", "sl", "mk"), 37f),
        TinyAsrPack("ko.tzf", "Korean", listOf("ko"), 38f),
        TinyAsrPack("vi.tzf", "Vietnamese", listOf("vi"), 37f),
        TinyAsrPack("nl-sv-no-da-is-af.tzf", "Dutch · Swedish · Norwegian · Danish · Icelandic · Afrikaans", listOf("nl", "sv", "no", "da", "is", "af"), 38f),
        TinyAsrPack("ja.tzf", "Japanese", listOf("ja"), 39f),
        TinyAsrPack("he.tzf", "Hebrew", listOf("he"), 38f),
        TinyAsrPack("kk-ky.tzf", "Kazakh · Kyrgyz", listOf("kk", "ky"), 38f),
        TinyAsrPack("en-fa.tzf", "English · Persian", listOf("en", "fa"), 30f),
        TinyAsrPack("en-km.tzf", "English · Khmer", listOf("en", "km"), 30f),
        TinyAsrPack("uz.tzf", "Uzbek", listOf("uz"), 34f),
        TinyAsrPack("fa.tzf", "Persian", listOf("fa"), 36f),
        TinyAsrPack("hu-fi-et.tzf", "Hungarian · Finnish · Estonian", listOf("hu", "fi", "et"), 38f),
        TinyAsrPack("ka-hy.tzf", "Georgian · Armenian", listOf("ka", "hy"), 37f),
        TinyAsrPack("ku.tzf", "Kurdish", listOf("ku"), 37f),
        TinyAsrPack("lt-lv.tzf", "Lithuanian · Latvian", listOf("lt", "lv"), 37f),
        TinyAsrPack("mn.tzf", "Mongolian", listOf("mn"), 37f),
        TinyAsrPack("my.tzf", "Burmese", listOf("my"), 36f),
        TinyAsrPack("ro-sq.tzf", "Romanian · Albanian", listOf("ro", "sq"), 37f),
        TinyAsrPack("ta-te-kn-ml.tzf", "Tamil · Telugu · Kannada · Malayalam", listOf("ta", "te", "kn", "ml"), 39f),
        TinyAsrPack("tg.tzf", "Tajik", listOf("tg"), 37f),
        TinyAsrPack("th-lo.tzf", "Thai · Lao", listOf("th", "lo"), 37f),
        TinyAsrPack("tk.tzf", "Turkmen", listOf("tk"), 37f),
        TinyAsrPack("tt-ba.tzf", "Tatar · Bashkir", listOf("tt", "ba"), 38f),
        TinyAsrPack("yue.tzf", "Cantonese", listOf("yue"), 40f),
        TinyAsrPack("gu-bn-pa-si-or-as.tzf", "Gujarati · Bengali · Punjabi · Sinhala · Odia · Assamese", listOf("gu", "bn", "pa", "si", "or", "as"), 38f),
        TinyAsrPack("am.tzf", "Amharic", listOf("am"), 37f),
        TinyAsrPack("be.tzf", "Belarusian", listOf("be"), 37f),
        TinyAsrPack("el.tzf", "Greek", listOf("el"), 36f),
        TinyAsrPack("bn.tzf", "Bengali", listOf("bn"), 36f),
    )

    private val LANG_NAMES = mapOf(
        "en" to "English", "es" to "Spanish", "it" to "Italian", "pt" to "Portuguese",
        "ru" to "Russian", "uk" to "Ukrainian", "fr" to "French", "de" to "German",
        "ar" to "Arabic", "zh" to "Chinese", "hi" to "Hindi", "mr" to "Marathi", "ur" to "Urdu",
        "id" to "Indonesian", "ms" to "Malay", "tr" to "Turkish", "az" to "Azerbaijani",
        "pl" to "Polish", "cs" to "Czech", "sk" to "Slovak", "bg" to "Bulgarian", "sr" to "Serbian",
        "hr" to "Croatian", "bs" to "Bosnian", "sl" to "Slovenian", "mk" to "Macedonian",
        "ko" to "Korean", "vi" to "Vietnamese", "nl" to "Dutch", "sv" to "Swedish", "no" to "Norwegian",
        "da" to "Danish", "is" to "Icelandic", "af" to "Afrikaans", "ja" to "Japanese", "he" to "Hebrew",
        "kk" to "Kazakh", "ky" to "Kyrgyz", "fa" to "Persian", "km" to "Khmer", "uz" to "Uzbek",
        "hu" to "Hungarian", "fi" to "Finnish", "et" to "Estonian", "ka" to "Georgian", "hy" to "Armenian",
        "ku" to "Kurdish", "lt" to "Lithuanian", "lv" to "Latvian", "mn" to "Mongolian", "my" to "Burmese",
        "ro" to "Romanian", "sq" to "Albanian", "ta" to "Tamil", "te" to "Telugu", "kn" to "Kannada",
        "ml" to "Malayalam", "tg" to "Tajik", "th" to "Thai", "lo" to "Lao", "tk" to "Turkmen",
        "tt" to "Tatar", "ba" to "Bashkir", "yue" to "Cantonese", "gu" to "Gujarati", "bn" to "Bengali",
        "pa" to "Punjabi", "si" to "Sinhala", "or" to "Odia", "as" to "Assamese", "am" to "Amharic",
        "be" to "Belarusian", "el" to "Greek",
    )

    fun langName(code: String): String = LANG_NAMES[code] ?: code

    fun pack(file: String?): TinyAsrPack? = packs.firstOrNull { it.file == file }

    /** The bundled engine ships arm64-v8a and x86_64 libraries. */
    fun supported(): Boolean = Build.SUPPORTED_64_BIT_ABIS.any { it == "arm64-v8a" || it == "x86_64" }

    fun dir(ctx: Context): File = File(ctx.filesDir, "tinyasr/models").apply { mkdirs() }
    fun modelFile(ctx: Context, pack: TinyAsrPack): File = File(dir(ctx), pack.file)
    fun vadFile(ctx: Context): File = File(dir(ctx), VAD_FILE)
    fun paraFile(ctx: Context): File = File(dir(ctx), PARA_FILE)

    fun isReady(ctx: Context, pack: TinyAsrPack): Boolean = modelFile(ctx, pack).isFile && vadFile(ctx).isFile
    fun hasPara(ctx: Context): Boolean = paraFile(ctx).isFile

    /** Best model pack for a phone language (e.g. "fr" → French · German), falling back to the default. */
    fun defaultPackFor(language: String): TinyAsrPack {
        val l = language.lowercase(Locale.ROOT)
        return packs.firstOrNull { l in it.languages } ?: packs.first()
    }

    // ------------------------------------------------------------- settings

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("dictation", Context.MODE_PRIVATE)

    /** "tinyasr" (default) or "phone" (the phone's own speech recognizer). */
    fun backend(ctx: Context): String = prefs(ctx).getString("backend", "tinyasr") ?: "tinyasr"
    fun setBackend(ctx: Context, value: String) = prefs(ctx).edit().putString("backend", value).apply()

    fun selectedPack(ctx: Context): TinyAsrPack =
        pack(prefs(ctx).getString("pack", null)) ?: defaultPackFor(Locale.getDefault().language)

    fun setPack(ctx: Context, file: String) {
        prefs(ctx).edit().putString("pack", file).remove("lang").apply()
    }

    fun selectedLanguage(ctx: Context, pack: TinyAsrPack): String {
        val saved = prefs(ctx).getString("lang", null)
        if (saved != null && saved in pack.languages) return saved
        val locale = Locale.getDefault().language.lowercase(Locale.ROOT)
        return if (locale in pack.languages) locale else pack.languages.first()
    }

    fun setLanguage(ctx: Context, code: String) = prefs(ctx).edit().putString("lang", code).apply()

    fun paragraphs(ctx: Context): Boolean = prefs(ctx).getBoolean("paragraphs", false)
    fun setParagraphs(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("paragraphs", on).apply()

    // ------------------------------------------------------------- download

    /** Downloads the model pack + Silero VAD (+ tinypar when paragraphing is on). Blocking; call on an IO thread. */
    @Throws(IOException::class)
    fun download(ctx: Context, pack: TinyAsrPack, onProgress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }) {
        if (!modelFile(ctx, pack).isFile) {
            downloadGz(BASE + pack.file + ".gz", modelFile(ctx, pack), 0f, 0.94f, onProgress, cancelled)
        } else onProgress(0.94f)
        if (!vadFile(ctx).isFile) {
            downloadGz(BASE + VAD_FILE + ".gz", vadFile(ctx), 0.94f, 0.99f, onProgress, cancelled)
        } else onProgress(0.99f)
        if (paragraphs(ctx) && !paraFile(ctx).isFile) {
            downloadGz(BASE + PARA_FILE + ".gz", paraFile(ctx), 0.99f, 1f, onProgress, cancelled)
        }
        onProgress(1f)
    }

    /** Downloads only the paragraph model (tinypar.tpar). Blocking. */
    @Throws(IOException::class)
    fun downloadPara(ctx: Context, onProgress: (Float) -> Unit = {}) {
        if (!paraFile(ctx).isFile) downloadGz(BASE + PARA_FILE + ".gz", paraFile(ctx), 0f, 1f, onProgress) { false }
        onProgress(1f)
    }

    private fun downloadGz(url: String, dest: File, from: Float, to: Float, onProgress: (Float) -> Unit, cancelled: () -> Boolean) {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        try {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Saturn/1.0")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("couldn't download ${dest.name} (HTTP ${conn.responseCode})")
                val total = conn.contentLengthLong
                val counting = object : FilterInputStream(conn.inputStream.buffered()) {
                    var count = 0L
                    override fun read(): Int = super.read().also { if (it >= 0) count++ }
                    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
                }
                GZIPInputStream(counting).use { input ->
                    tmp.outputStream().buffered().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancelled()) throw IOException("Download cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (total > 0) onProgress(from + (to - from) * (counting.count.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (tmp.length() < 1024L) throw IOException("${dest.name} downloaded empty")
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("couldn't save ${dest.name}")
            onProgress(to)
        } catch (e: IOException) {
            tmp.delete()
            throw e
        } catch (e: Exception) {
            tmp.delete()
            throw IOException("couldn't download ${dest.name}: ${e.message ?: e}", e)
        }
    }

    // --------------------------------------------------------------- engine

    private var models: TinyAsrModels? = null
    private var modelsKey: String? = null

    /**
     * Loads (or reuses) the native model for [pack]. Kept loaded for the app process:
     * about 120 MiB RAM, so the next dictation starts instantly.
     */
    @Synchronized
    @Throws(IOException::class)
    fun models(ctx: Context, pack: TinyAsrPack, paragraphs: Boolean): TinyAsrModels {
        val para = if (paragraphs && hasPara(ctx)) paraFile(ctx) else null
        val key = pack.file + "|" + (para?.absolutePath ?: "")
        models?.let { if (modelsKey == key) return it }
        close()
        if (!isReady(ctx, pack)) throw IOException("The ${pack.title} model isn't downloaded yet")
        val m = try {
            TinyAsrModels.loadFile(modelFile(ctx, pack), vadFile(ctx))
        } catch (e: Throwable) {
            throw IOException(e.message ?: "Couldn't load the tinyasr model", e)
        }
        runCatching { m.setThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4)) }
        if (para != null) runCatching { m.setParaFile(para) }
        models = m
        modelsKey = key
        return m
    }

    @Synchronized
    fun close() {
        runCatching { models?.close() }
        models = null
        modelsKey = null
    }
}

/**
 * Turns tinyasr's streaming JSON events into plain text.
 * Events: commit (append final words), partial (replace the open words), replace (replace everything at finish).
 */
class TinyAsrTranscript {
    private data class Piece(val text: String, val join: Boolean)

    private val committed = mutableListOf<Piece>()
    private val open = mutableListOf<Piece>()
    private val tail = mutableListOf<Piece>()

    val text: String get() = render(committed + open + tail)

    /** Applies one JSON event array and returns the current transcript. */
    fun apply(json: String?): String {
        if (json.isNullOrBlank()) return text
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return text
        for (i in 0 until arr.length()) {
            val ev = arr.optJSONObject(i) ?: continue
            when (ev.optString("type")) {
                "commit" -> {
                    committed.addAll(pieces(ev.optJSONArray("words")))
                    open.clear()
                    tail.clear()
                }
                "partial" -> {
                    open.clear()
                    open.addAll(pieces(ev.optJSONArray("open")))
                    tail.clear()
                    tail.addAll(pieces(ev.optJSONArray("tail")))
                }
                "replace" -> {
                    committed.clear()
                    committed.addAll(pieces(ev.optJSONArray("words")))
                    open.clear()
                    tail.clear()
                }
            }
        }
        return text
    }

    private fun pieces(a: JSONArray?): List<Piece> {
        if (a == null) return emptyList()
        val out = ArrayList<Piece>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val t = o.optString("text")
            if (t.isNotEmpty()) out.add(Piece(t, o.optBoolean("join", false)))
        }
        return out
    }

    companion object {
        private fun render(words: List<Piece>): String {
            val sb = StringBuilder()
            for (p in words) {
                val w = p.text
                if (w.isEmpty()) continue
                if (sb.isNotEmpty()) {
                    val prev = sb[sb.length - 1]
                    val first = w[0]
                    val noSpace = p.join || first == '\n' || prev == '\n' || prev == ' ' ||
                        noSpaceScript(prev) || noSpaceScript(first) ||
                        first in ",.!?;:%)]}»”’…" || prev in "([{«“‘"
                    if (!noSpace) sb.append(' ')
                }
                sb.append(w)
            }
            return sb.toString()
        }

        /** Scripts written without spaces between words (CJK, Khmer, Thai, Lao, Burmese). */
        private fun noSpaceScript(c: Char): Boolean = when (c.code) {
            in 0x0E00..0x0EFF,   // Thai, Lao
            in 0x1000..0x109F,   // Burmese
            in 0x1780..0x17FF,   // Khmer
            in 0x2E80..0x9FFF,   // CJK radicals, kana, ideographs
            in 0xF900..0xFAFF,   // CJK compatibility ideographs
            in 0xFF00..0xFFEF -> true // full-width forms
            else -> false
        }
    }
}
