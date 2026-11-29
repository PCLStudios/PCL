package com.pcl.chronoslock

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.zip.ZipInputStream
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * PCL's own offline speech recogniser (Vosk). It works on every phone, even ones with no Google speech service
 * (custom ROMs such as crDroid, some Vivo / Xiaomi / Huawei builds), and it reads the microphone directly, so it never
 * takes audio focus: music and videos keep playing.
 *
 * Several languages can be installed and run together (for example English + Hindi), so a command is understood in
 * whichever language it was spoken in. Models are downloaded once from alphacephei.com.
 */
object VoskMic {
    enum class State { MISSING, DOWNLOADING, READY, ERROR }

    class Lang(val id: String, val label: String, val note: String, val folder: String, val mb: Int)

    val LANGS = listOf(
        Lang("en-us", "English (US)", "Standard English. Best all-round choice.", "vosk-model-small-en-us-0.15", 40),
        Lang("en-in", "English (India / Pakistan accent)", "Tuned for South Asian accents.", "vosk-model-small-en-in-0.4", 36),
        Lang("hi", "Hindi / Urdu (Roman Hindi, Roman Urdu)", "Say commands in Hinglish or Urdu.", "vosk-model-small-hi-0.22", 42),
        Lang("es", "Spanish (Español)", "Comandos en español.", "vosk-model-small-es-0.42", 39)
    )

    class Status(val state: State = State.MISSING, val progress: Float = 0f, val message: String = "")

    val status = MutableStateFlow(LANGS.associate { it.id to Status() })

    private val main = Handler(Looper.getMainLooper())
    private val models = HashMap<String, Model>()

    class Run { @Volatile var stop = false }

    fun lang(id: String) = LANGS.firstOrNull { it.id == id }
    private fun dir(ctx: Context, id: String) = File(ctx.filesDir, "vosk/${lang(id)?.folder ?: id}")
    private fun installed(ctx: Context, id: String) = File(dir(ctx, id), "am").isDirectory && File(dir(ctx, id), "conf").isDirectory

    private fun set(id: String, s: Status) { main.post { status.value = status.value + (id to s) } }

    fun init(ctx: Context) {
        val cur = status.value
        status.value = LANGS.associate { l ->
            val old = cur[l.id]
            l.id to if (old?.state == State.DOWNLOADING) old else if (installed(ctx, l.id)) Status(State.READY) else Status()
        }
    }

    fun readyIds(): List<String> = LANGS.map { it.id }.filter { status.value[it]?.state == State.READY }
    fun anyReady() = readyIds().isNotEmpty()
    fun isReady(id: String) = status.value[id]?.state == State.READY
    fun anyDownloading() = status.value.values.any { it.state == State.DOWNLOADING }

    private fun friendly(t: Throwable): String = when (t) {
        is UnknownHostException -> "No internet connection"
        is SocketTimeoutException -> "The connection timed out"
        else -> t.message ?: t.javaClass.simpleName
    }

    /** Downloads and unpacks one language. Retries a few times; safe to call again after a failure. */
    fun download(ctx: Context, id: String, onDone: (Boolean) -> Unit = {}) {
        val l = lang(id) ?: return
        if (status.value[id]?.state == State.DOWNLOADING) return
        val app = ctx.applicationContext
        set(id, Status(State.DOWNLOADING, 0f, "Connecting…"))
        Thread {
            var ok = false
            var err = ""
            if (app.filesDir.usableSpace < 250L * 1024 * 1024) err = "Not enough free storage (about 250 MB needed)"
            else for (attempt in 1..3) {
                try {
                    fetch(app, l)
                    ok = true
                    break
                } catch (t: Throwable) {
                    err = friendly(t)
                    set(id, Status(State.DOWNLOADING, 0f, "Retrying ($attempt/3)…"))
                    try { Thread.sleep(2000) } catch (e: InterruptedException) { }
                }
            }
            main.post {
                models.remove(id)
                status.value = status.value + (id to if (ok) Status(State.READY, 1f, "Installed") else Status(State.ERROR, 0f, "Failed: $err"))
                onDone(ok)
            }
        }.start()
    }

    private fun fetch(app: Context, l: Lang) {
        val zip = File(app.cacheDir, "vosk-${l.id}.zip")
        val c = URL("https://alphacephei.com/vosk/models/${l.folder}.zip").openConnection() as HttpURLConnection
        c.connectTimeout = 20000; c.readTimeout = 30000; c.instanceFollowRedirects = true
        if (c.responseCode !in 200..299) throw IllegalStateException("Server answered HTTP ${c.responseCode}")
        val total = c.contentLengthLong.takeIf { it > 0 } ?: (l.mb * 1_000_000L)
        var done = 0L
        c.inputStream.use { inp -> FileOutputStream(zip).use { out ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = inp.read(buf); if (n < 0) break
                out.write(buf, 0, n); done += n
                set(l.id, Status(State.DOWNLOADING, (done.toFloat() / total).coerceIn(0f, 0.9f), "Downloading… ${done / 1_000_000} of ${total / 1_000_000} MB"))
            }
        } }
        c.disconnect()
        set(l.id, Status(State.DOWNLOADING, 0.92f, "Unpacking…"))
        val tmp = File(app.filesDir, "vosk_tmp_${l.id}"); tmp.deleteRecursively(); tmp.mkdirs()
        val tmpPath = tmp.canonicalPath
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val f = File(tmp, e.name)
                if (!f.canonicalPath.startsWith(tmpPath)) continue          // never write outside the folder
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); FileOutputStream(f).use { zin.copyTo(it) } }
            }
        }
        val target = dir(app, l.id)
        target.deleteRecursively(); target.parentFile?.mkdirs()
        if (!File(tmp, l.folder).renameTo(target)) throw IllegalStateException("Could not install the model")
        tmp.deleteRecursively(); zip.delete()
    }

    fun delete(ctx: Context, id: String) {
        models.remove(id)
        dir(ctx, id).deleteRecursively()
        set(id, Status())
    }

    @Synchronized private fun load(ctx: Context, id: String): Model? {
        models[id]?.let { return it }
        if (!installed(ctx, id)) return null
        return try { Model(dir(ctx, id).absolutePath).also { models[id] = it } } catch (t: Throwable) { null }
    }

    // ---- loudness helpers ----
    private class Agc { var gain = 1f }

    private fun rms(buf: ByteArray, n: Int): Double {
        var sum = 0.0
        var i = 0
        while (i + 1 < n) { val v = (buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8); sum += (v * v).toDouble(); i += 2 }
        return sqrt(sum / (n / 2).coerceAtLeast(1))
    }

    /** Quiet phone microphones are a top cause of bad recognition. mode: 0 = auto, 1 = off, 2..4 = x2, x4, x6. */
    private fun boost(buf: ByteArray, n: Int, mode: Int, agc: Agc) {
        if (mode == 1) return
        val fixed = when (mode) { 2 -> 2f; 3 -> 4f; 4 -> 6f; else -> 0f }
        val g: Float
        if (fixed > 0f) g = fixed
        else {
            val r = rms(buf, n)
            val want = if (r > 120.0) (3000.0 / r).toFloat().coerceIn(1f, 10f) else agc.gain.coerceAtMost(4f)   // hold the gain through silence
            agc.gain += (want - agc.gain) * 0.25f
            g = agc.gain
        }
        if (g <= 1.02f) return
        var i = 0
        while (i + 1 < n) {
            val v = (buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)
            val o = (v * g).toInt().coerceIn(-32768, 32767)
            buf[i] = (o and 0xFF).toByte(); buf[i + 1] = ((o shr 8) and 0xFF).toByte()
            i += 2
        }
    }

    /**
     * Starts listening on a background thread with one recogniser per language in [ids]. Callbacks arrive on the main thread.
     * [source]: 0 auto, 1 raw microphone, 2 voice-recognition microphone. [boostMode]: see [boost].
     */
    @SuppressLint("MissingPermission")
    fun start(
        ctx: Context, ids: List<String>, boostMode: Int, source: Int,
        onPartial: (String) -> Unit, onFinal: (String) -> Unit, onLevel: (Float) -> Unit, onFail: (String) -> Unit
    ): Run {
        val run = Run()
        val app = ctx.applicationContext
        Thread {
            var ar: AudioRecord? = null
            val recs = ArrayList<Recognizer>()
            try {
                for (id in ids) { val m = load(app, id) ?: continue; recs.add(Recognizer(m, 16000f)) }
                if (recs.isEmpty()) throw IllegalStateException("Speech model not installed")
                val rate = 16000
                val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val size = maxOf(min, 8192)
                val sources = when (source) {
                    1 -> listOf(MediaRecorder.AudioSource.MIC)
                    2 -> listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    else -> listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
                }
                for (src in sources) {
                    val a = AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                    if (a.state == AudioRecord.STATE_INITIALIZED) { ar = a; break } else a.release()
                }
                val rec = ar ?: throw IllegalStateException("Microphone unavailable")
                rec.startRecording()
                val buf = ByteArray(4096)
                val agc = Agc()
                val lastPartial = Array(recs.size) { "" }
                while (!run.stop) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n < 0) throw IllegalStateException("Microphone read error $n")
                    if (n == 0) continue
                    boost(buf, n, boostMode, agc)
                    val lvl = (((20.0 * log10(rms(buf, n) + 1.0)) - 30.0) / 40.0).toFloat().coerceIn(0f, 1f)
                    main.post { if (!run.stop) onLevel(lvl) }
                    for ((k, r) in recs.withIndex()) {
                        if (r.acceptWaveForm(buf, n)) {
                            val t = JSONObject(r.result).optString("text")
                            lastPartial[k] = ""
                            if (t.isNotBlank()) main.post { if (!run.stop) onFinal(t) }
                        } else {
                            val p = JSONObject(r.partialResult).optString("partial")
                            if (p.isNotBlank() && p != lastPartial[k]) { lastPartial[k] = p; main.post { if (!run.stop) onPartial(p) } }
                        }
                    }
                }
            } catch (t: Throwable) {
                if (!run.stop) main.post { onFail(t.message ?: t.javaClass.simpleName) }
            } finally {
                runCatching { ar?.stop() }; runCatching { ar?.release() }; recs.forEach { runCatching { it.close() } }
            }
        }.start()
        return run
    }
}
