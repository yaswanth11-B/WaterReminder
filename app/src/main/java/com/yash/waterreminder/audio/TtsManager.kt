package com.yash.waterreminder.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.Locale

data class TtsVoiceOption(val name: String, val languageTag: String, val quality: Int)
data class TtsEngineOption(val packageName: String, val label: String)

data class TtsStatus(
    val ready: Boolean = false,
    val engineName: String = "Checking text-to-speech engine…",
    val languageTag: String = "",
    val voiceName: String = "",
    val voices: List<TtsVoiceOption> = emptyList(),
    val engines: List<TtsEngineOption> = emptyList(),
    val enginePackage: String = "",
    val error: String? = null
)

class TtsManager(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(TtsStatus())
    val status: StateFlow<TtsStatus> = _status

    private var tts: TextToSpeech? = null
    private var initialized = false
    private var pendingSpeechText: String? = null
    private var pendingOnComplete: (() -> Unit)? = null
    private var languageTag = ""
    private var voiceName: String? = null
    private var speechRate = 1f
    private var pitch = 1f
    private var selectedEnginePackage = ""
    private var fallbackNotice: String? = null

    init {
        tts = TextToSpeech(appContext, this)
    }

    override fun onInit(status: Int) {
        val engine = tts
        if (status != TextToSpeech.SUCCESS || engine == null) {
            initialized = false
            if (selectedEnginePackage.isNotBlank()) {
                selectedEnginePackage = ""
                fallbackNotice = "Selected TTS engine is unavailable. Using the device default engine."
                tts = TextToSpeech(appContext, this)
                return
            }
            _status.value = TtsStatus(error = "Text-to-speech engine could not initialize (code $status). Check that an engine is installed and enabled.")
            return
        }
        initialized = true
        val voices = runCatching {
            engine.voices.orEmpty().map { it.toOption() }.sortedWith(compareBy({ it.languageTag }, { it.name }))
        }.getOrDefault(emptyList())
        val engines = runCatching { engine.engines.orEmpty().map { TtsEngineOption(it.name, it.label?.toString() ?: it.name) }.sortedBy { it.label } }.getOrDefault(emptyList())
        val actualPackage = selectedEnginePackage.ifBlank { engine.defaultEngine.orEmpty() }
        val engineInfo = runCatching { engine.engines.firstOrNull { it.name == actualPackage }?.label?.toString() }
            .getOrNull() ?: "Android text-to-speech"
        _status.value = TtsStatus(ready = true, engineName = engineInfo, voices = voices, engines = engines, enginePackage = actualPackage)
        applyConfiguration()
        pendingSpeechText?.let { text ->
            speakInternal(text, pendingOnComplete)
            pendingSpeechText = null
            pendingOnComplete = null
        }
    }

    fun configure(languageTag: String, voiceName: String?, rate: Float, pitch: Float, enginePackage: String = "") {
        this.languageTag = languageTag
        this.voiceName = voiceName
        this.speechRate = rate.coerceIn(0.5f, 2f)
        this.pitch = pitch.coerceIn(0.5f, 2f)
        if (selectedEnginePackage != enginePackage) {
            selectedEnginePackage = enginePackage
            runCatching { tts?.stop(); tts?.shutdown() }
            initialized = false
            _status.value = _status.value.copy(ready = false, error = null)
            tts = if (enginePackage.isBlank()) TextToSpeech(appContext, this) else TextToSpeech(appContext, this, enginePackage)
            return
        }
        if (initialized) applyConfiguration()
    }

    private fun applyConfiguration() {
        val engine = tts ?: return
        val requestedLocale = if (languageTag.isBlank()) Locale.getDefault() else Locale.forLanguageTag(languageTag)
        val languageResult = runCatching { engine.setLanguage(requestedLocale) }.getOrDefault(TextToSpeech.ERROR)
        engine.setSpeechRate(speechRate)
        engine.setPitch(pitch)
        val options = _status.value.voices
        val requestedVoice = voiceName?.let { name -> engine.voices?.firstOrNull { it.name == name } }
        val voiceResult = if (voiceName != null && requestedVoice == null) "Selected voice is no longer available." else null
        if (requestedVoice != null) engine.voice = requestedVoice
        val languageError = when (languageResult) {
            TextToSpeech.LANG_MISSING_DATA -> "Language data is missing. Install it in your device's text-to-speech settings."
            TextToSpeech.LANG_NOT_SUPPORTED, TextToSpeech.ERROR -> "Selected language is unavailable in the installed TTS engine."
            else -> null
        }
        val currentVoice = runCatching { engine.voice }.getOrNull()
        _status.value = _status.value.copy(
            ready = initialized,
            languageTag = currentVoice?.locale?.toLanguageTag() ?: requestedLocale.toLanguageTag(),
            voiceName = currentVoice?.name ?: "Engine default",
            error = voiceResult ?: languageError ?: fallbackNotice
        )
    }

    fun speak(text: String, onComplete: (() -> Unit)? = null) {
        if (!initialized) {
            pendingSpeechText = text
            pendingOnComplete = onComplete
            return
        }
        speakInternal(text, onComplete)
    }

    private fun speakInternal(text: String, onComplete: (() -> Unit)?) {
        if (text.isBlank()) {
            _status.value = _status.value.copy(error = "Enter a message before previewing speech.")
            onComplete?.invoke()
            return
        }
        val utteranceId = "water_reminder_tts_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { _status.value = _status.value.copy(error = null) }
            override fun onDone(utteranceId: String?) { onComplete?.invoke() }
            override fun onError(utteranceId: String?) {
                _status.value = _status.value.copy(error = "Text-to-speech failed while speaking.")
                onComplete?.invoke()
            }
        })
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            _status.value = _status.value.copy(error = "The TTS engine rejected this speech request.")
            onComplete?.invoke()
        }
    }

    fun synthesizeToFile(text: String, outputFile: File, onComplete: (Boolean) -> Unit) {
        if (!initialized || text.isBlank()) {
            onComplete(false)
            return
        }
        val utteranceId = "water_reminder_synth_${System.currentTimeMillis()}"
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { onComplete(true) }
            override fun onError(utteranceId: String?) { onComplete(false) }
        })
        if (tts?.synthesizeToFile(text, null, outputFile, utteranceId) == TextToSpeech.ERROR) onComplete(false)
    }

    fun shutdown() {
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        initialized = false
    }

    private fun Voice.toOption() = TtsVoiceOption(name, locale.toLanguageTag(), quality)
}
