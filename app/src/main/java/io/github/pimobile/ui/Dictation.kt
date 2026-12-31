package io.github.pimobile.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.imgndragon.tinyasr.TinyAsrSession
import io.github.pimobile.device.TinyAsr
import io.github.pimobile.device.TinyAsrPack
import io.github.pimobile.device.TinyAsrTranscript
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * In-app dictation (no system pop-up). Uses on-device tinyasr when its model is
 * downloaded (the default), and falls back to the phone's speech recognizer.
 * Main thread only.
 */
class Dictation(private val ctx: Context) {
    var listening by mutableStateOf(false)
        private set
    /** Mic level 0..1 for the pulse. */
    var level by mutableFloatStateOf(0f)
        private set

    private var rec: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    private var gen = 0
    private var stopFlag: AtomicBoolean? = null
    private var cancelFlag: AtomicBoolean? = null
    @Volatile private var tinyActive = false
    private var systemReady = false
    private var watchdog: Runnable? = null

    /** False when the chosen backend can't listen on this phone. */
    val available: Boolean get() = when (TinyAsr.backend(ctx)) {
        "phone" -> systemAvailable
        else -> TinyAsr.supported() || systemAvailable
    }

    private val systemAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(ctx) ||
            (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx))

    /** The tinyasr model pack that still has to be downloaded, or null when tinyasr is ready (or not in use). */
    fun missingModel(): TinyAsrPack? {
        if (TinyAsr.backend(ctx) != "tinyasr" || !TinyAsr.supported()) return null
        val pack = TinyAsr.selectedPack(ctx)
        return if (TinyAsr.isReady(ctx, pack)) null else pack
    }

    fun start(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        stopAndRelease()
        val pack = TinyAsr.selectedPack(ctx)
        if (TinyAsr.backend(ctx) == "tinyasr" && TinyAsr.supported() && TinyAsr.isReady(ctx, pack)) {
            startTinyAsr(pack, onPartial, onFinal, onError)
        } else {
            startSystem(onPartial, onFinal, onError)
        }
    }

    // --------------------------------------------------------------- tinyasr

    @SuppressLint("MissingPermission")
    private fun startTinyAsr(pack: TinyAsrPack, onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        val lang = TinyAsr.selectedLanguage(ctx, pack)
        val paragraphs = TinyAsr.paragraphs(ctx)
        val myGen = ++gen
        val stop = AtomicBoolean(false)
        val cancel = AtomicBoolean(false)
        stopFlag = stop
        cancelFlag = cancel
        tinyActive = true
        listening = true
        level = 0f
        val audioStarted = AtomicBoolean(false)
        // Native model loading or AudioRecord can fail silently; don't leave the UI stuck on "Listening…".
        arm(8_000) {
            if (gen == myGen && !audioStarted.get()) {
                cancel.set(true)
                stop.set(true)
                gen++
                tinyActive = false
                listening = false
                level = 0f
                onError("On-device dictation didn't start")
            }
        }
        thread(name = "tinyasr-dictation") {
            var session: TinyAsrSession? = null
            var mic: AudioRecord? = null
            var finalText: String? = null
            var error: Throwable? = null
            try {
                val models = TinyAsr.models(ctx, pack, paragraphs)
                if (stop.get() || cancel.get()) return@thread
                val s = models.openSession(language = lang, beam = 4)
                session = s
                if (stop.get() || cancel.get()) return@thread
                val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    .coerceAtLeast(3200)
                val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
                mic = r
                if (r.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("Microphone couldn't be opened")
                r.startRecording()
                if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("Microphone didn't start")
                audioStarted.set(true)
                val transcript = TinyAsrTranscript()
                val shorts = ShortArray(CHUNK)
                val floats = FloatArray(CHUNK)
                while (!stop.get()) {
                    val n = r.read(shorts, 0, shorts.size)
                    if (n <= 0) {
                        if (n < 0) break
                        continue
                    }
                    var sum = 0.0
                    for (i in 0 until n) {
                        val v = shorts[i] / 32768f
                        floats[i] = v
                        sum += v * v
                    }
                    val lvl = (sqrt(sum / n).toFloat() * 7f).coerceIn(0f, 1f)
                    val pcm = if (n == floats.size) floats else floats.copyOf(n)
                    val events = s.push(pcm)
                    val text = transcript.apply(events)
                    main.post {
                        if (gen == myGen) {
                            level = lvl
                            if (text.isNotBlank()) onPartial(text)
                        }
                    }
                }
                if (!cancel.get()) finalText = transcript.apply(s.finish())
            } catch (e: Throwable) {
                if (!cancel.get()) error = e
            } finally {
                runCatching { mic?.stop() }
                runCatching { mic?.release() }
                runCatching { session?.close() }
                val fin = finalText
                val err = error
                main.post {
                    if (gen != myGen) return@post
                    tinyActive = false
                    listening = false
                    level = 0f
                    when {
                        err != null -> if (systemAvailable) startSystem(onPartial, onFinal, onError)
                            else onError(err.message ?: "On-device dictation failed")
                        fin != null && fin.isNotBlank() -> onFinal(fin)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------- phone recognizer

    private fun startSystem(onPartial: (String) -> Unit, onFinal: (String) -> Unit, onError: (String) -> Unit) {
        val myGen = ++gen
        systemReady = false
        val r = if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx))
            SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            private fun first(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            override fun onReadyForSpeech(params: Bundle?) {
                if (gen != myGen) return
                systemReady = true
                clearWatchdog()
                listening = true
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { level = 0f }
            override fun onPartialResults(partial: Bundle?) { if (gen == myGen) first(partial).takeIf { it.isNotBlank() }?.let(onPartial) }
            override fun onResults(results: Bundle?) {
                if (gen != myGen) return
                done()
                first(results).let(onFinal)
            }
            override fun onError(error: Int) {
                if (gen != myGen) return
                done()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> {}
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onError("Saturn needs microphone permission to listen")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> onError("Speech recognition needs a connection on this phone")
                    else -> onError("Couldn't hear that (error $error)")
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        listening = true
        arm(4_000) {
            if (gen == myGen && !systemReady) {
                gen++
                done()
                onError("The phone's speech recognizer didn't start")
            }
        }
        runCatching {
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        }.onFailure {
            if (gen == myGen) {
                gen++
                done()
                onError(it.message ?: "The phone's speech recognizer didn't start")
            }
        }
    }

    /** Stop listening; the final result still arrives. */
    fun stop() {
        if (tinyActive) {
            stopFlag?.set(true)
        } else if (!systemReady) {
            gen++
            done()
        } else {
            rec?.stopListening()
        }
    }

    private fun arm(ms: Long, action: () -> Unit) {
        clearWatchdog()
        val r = Runnable {
            watchdog = null
            action()
        }
        watchdog = r
        main.postDelayed(r, ms)
    }

    private fun clearWatchdog() {
        watchdog?.let { main.removeCallbacks(it) }
        watchdog = null
    }

    private fun done() {
        clearWatchdog()
        systemReady = false
        listening = false
        level = 0f
        runCatching { rec?.destroy() }
        rec = null
    }

    /** Cancel and release the microphone; no callbacks after this. */
    fun stopAndRelease() {
        gen++
        cancelFlag?.set(true)
        stopFlag?.set(true)
        tinyActive = false
        runCatching { rec?.cancel() }
        done()
    }

    private companion object {
        const val SAMPLE_RATE = 16000
        const val CHUNK = 1600 // 100 ms at 16 kHz
    }
}
