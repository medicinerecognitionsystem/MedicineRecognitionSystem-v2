package np.edu.mrs.swetsandhya.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import java.util.Locale

/** Reads sentences aloud with the phone's own text-to-speech. Main thread only. */
class Speaker(context: Context) {
    enum class State { SILENT, SPEAKING, UNAVAILABLE }

    var state by mutableStateOf(State.SILENT)
        private set

    private val mainThread = ContextCompat.getMainExecutor(context)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val speech = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    // Music gets quieter while we talk, and a phone call ends the talking.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(speech)
        .setOnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
            ) {
                stop()
            }
        }
        .build()

    /** What is being read, or waits for the engine to start. */
    private var sentences = emptyList<String>()

    /** Tells the current reading from one that was stopped. */
    private var reading = 0
    private var isReady = false

    // Posted, because a missing engine is reported before the constructor returns.
    private val engine = TextToSpeech(context) { status ->
        mainThread.execute { onStarted(status) }
    }

    init {
        engine.setAudioAttributes(speech)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit

            override fun onDone(id: String) = mainThread.execute { onFinished(id) }

            @Suppress("OVERRIDE_DEPRECATION") // Still abstract.
            override fun onError(id: String) = mainThread.execute { onFinished(id) }
        })
    }

    fun speak(sentences: List<String>) {
        if (state == State.UNAVAILABLE) return
        this.sentences = sentences
        reading++
        state = State.SPEAKING
        if (isReady) read()
    }

    fun stop() {
        if (state != State.SPEAKING) return
        reading++
        engine.stop()
        silence()
    }

    fun close() {
        stop()
        engine.shutdown()
    }

    private fun onStarted(status: Int) {
        // The labels are in English, whatever the phone is set to.
        val english = Locale.getDefault().takeIf { it.language == "en" } ?: Locale.US
        if (status != TextToSpeech.SUCCESS ||
            engine.setLanguage(english) < TextToSpeech.LANG_AVAILABLE
        ) {
            state = State.UNAVAILABLE
            return
        }
        isReady = true
        if (state == State.SPEAKING) read()
    }

    private fun read() {
        audio.requestAudioFocus(focus)
        sentences.forEachIndexed { index, sentence ->
            val queue = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(sentence, queue, null, id(index))
        }
    }

    private fun id(sentence: Int) = "$reading:$sentence"

    private fun onFinished(id: String) {
        if (id == id(sentences.lastIndex)) silence()
    }

    private fun silence() {
        audio.abandonAudioFocusRequest(focus)
        state = State.SILENT
    }
}
