package com.ghost.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Persistent toggleable Android SpeechRecognizer + TextToSpeech controller.
 * Once toggled active via [startListening], recognition keeps looping across
 * utterances, silences, and transient errors until [stopListening] is explicitly
 * called (or a fatal permission/audio error occurs).
 */
class VoiceController(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady: Boolean = false

    @Volatile
    private var sessionActive: Boolean = false
    @Volatile
    private var isSpeakingTts: Boolean = false
    @Volatile
    private var isReleased: Boolean = false

    private var restartRunnable: Runnable? = null
    private var ttsFallbackRunnable: Runnable? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            textToSpeech = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val result = textToSpeech?.setLanguage(Locale.getDefault())
                    ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED
                    textToSpeech?.setSpeechRate(1.03f)
                    textToSpeech?.setPitch(1.06f)
                    textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            onTtsFinished()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onTtsFinished()
                        }
                    })
                }
            }
        }.onFailure {
            Log.w(TAG, "TextToSpeech init failed", it)
        }
    }

    private fun onTtsFinished() {
        mainHandler.post {
            ttsFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
            ttsFallbackRunnable = null
            if (isSpeakingTts) {
                isSpeakingTts = false
                if (sessionActive && !isReleased) {
                    scheduleRestart(RESTART_AFTER_TTS_MS)
                }
            }
        }
    }

    fun startListening() {
        mainHandler.post {
            if (isReleased) return@post
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                sessionActive = false
                _isListening.value = false
                onListeningChanged(false)
                onError("Speech recognition is not available on this device.")
                return@post
            }
            stopSpeakingInternal()
            sessionActive = true
            _isListening.value = true
            _partialTranscript.value = ""
            onListeningChanged(true)
            beginRecognitionCycle()
        }
    }

    private fun beginRecognitionCycle() {
        cancelPendingRestart()
        destroyRecognizerOnly()

        if (!sessionActive || isReleased || isSpeakingTts) return

        val recognizer = runCatching {
            SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        }.getOrElse {
            Log.e(TAG, "Failed to create SpeechRecognizer", it)
            scheduleRestart(RESTART_AFTER_BUSY_MS)
            return
        }

        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                if (!sessionActive) {
                    destroyRecognizerOnly()
                    return
                }
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                // Keep session active; onResults or onError will restart recognition.
            }

            override fun onError(error: Int) {
                if (!sessionActive || isReleased) return
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        stopListening()
                        onError("Microphone permission is required.")
                    }

                    SpeechRecognizer.ERROR_AUDIO -> {
                        stopListening()
                        onError("Microphone audio error.")
                    }

                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        scheduleRestart(RESTART_AFTER_BUSY_MS)
                    }

                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
                        scheduleRestart(RESTART_AFTER_NETWORK_ERROR_MS)
                    }

                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_CLIENT -> {
                        scheduleRestart(RESTART_AFTER_SILENCE_MS)
                    }

                    else -> {
                        Log.w(TAG, "Recoverable voice error ($error); keeping session active")
                        scheduleRestart(RESTART_AFTER_SILENCE_MS)
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val best = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (best.isNotEmpty()) {
                    _partialTranscript.value = best
                    onResult(best)
                }
                if (sessionActive && !isReleased && !isSpeakingTts) {
                    scheduleRestart(RESTART_AFTER_RESULT_MS)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _partialTranscript.value = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        }

        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            Log.w(TAG, "startListening failed; retrying shortly", it)
            if (sessionActive && !isReleased && !isSpeakingTts) {
                scheduleRestart(RESTART_AFTER_BUSY_MS)
            }
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        cancelPendingRestart()
        if (!sessionActive || isReleased || isSpeakingTts) return
        val runnable = Runnable {
            if (sessionActive && !isReleased && !isSpeakingTts) {
                beginRecognitionCycle()
            }
        }
        restartRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingRestart() {
        restartRunnable?.let { mainHandler.removeCallbacks(it) }
        restartRunnable = null
    }

    private fun destroyRecognizerOnly() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    fun stopListening() {
        mainHandler.post {
            sessionActive = false
            cancelPendingRestart()
            destroyRecognizerOnly()
            _partialTranscript.value = ""
            if (_isListening.value) {
                _isListening.value = false
                onListeningChanged(false)
            }
        }
    }

    fun speak(text: String) {
        mainHandler.post {
            if (!ttsReady || text.isBlank() || isReleased) return@post
            val clipped = text.take(280)
            isSpeakingTts = true
            // Pause microphone capture during TTS playback so GHOST doesn't hear itself.
            if (sessionActive) {
                cancelPendingRestart()
                destroyRecognizerOnly()
            }
            val started = runCatching {
                textToSpeech?.speak(clipped, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_ID)
            }.getOrDefault(TextToSpeech.ERROR)

            if (started == TextToSpeech.ERROR) {
                onTtsFinished()
            } else {
                ttsFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
                val fallback = Runnable { onTtsFinished() }
                ttsFallbackRunnable = fallback
                val estDurationMs = (clipped.length * 80L).coerceIn(3500L, 12000L)
                mainHandler.postDelayed(fallback, estDurationMs)
            }
        }
    }

    private fun stopSpeakingInternal() {
        ttsFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFallbackRunnable = null
        isSpeakingTts = false
        runCatching { textToSpeech?.stop() }
    }

    fun stopSpeaking() {
        mainHandler.post { stopSpeakingInternal() }
    }

    fun release() {
        isReleased = true
        sessionActive = false
        cancelPendingRestart()
        ttsFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        ttsFallbackRunnable = null
        destroyRecognizerOnly()
        runCatching {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        }
        textToSpeech = null
        ttsReady = false
        _isListening.value = false
        _partialTranscript.value = ""
    }

    companion object {
        private const val TAG = "VoiceController"
        private const val UTTERANCE_ID = "ghost_reply"
        private const val RESTART_AFTER_RESULT_MS = 450L
        private const val RESTART_AFTER_SILENCE_MS = 380L
        private const val RESTART_AFTER_TTS_MS = 350L
        private const val RESTART_AFTER_BUSY_MS = 1200L
        private const val RESTART_AFTER_NETWORK_ERROR_MS = 1800L
    }
}
