package ai.virus.mobile.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

enum class VoiceStyle(val title: String, val pitch: Float, val rate: Float) {
    CYBERPUNK("Cyberpunk", 0.82f, 0.94f),
    ROBOT("Robot", 0.68f, 0.86f),
    AI_CORE("AI Core", 1.0f, 0.96f)
}

enum class VoiceGender(val title: String) {
    FEMALE("Женский"),
    MALE("Мужской")
}

/**
 * Android TTS adapter. Voice gender depends on voices installed in the device's
 * speech engine; style presets tune pitch/rate and never promise unavailable voices.
 */
class VirusVoice(context: Context, private val onReady: (Boolean) -> Unit = {}) :
    TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var style: VoiceStyle = VoiceStyle.CYBERPUNK
    var gender: VoiceGender = VoiceGender.FEMALE

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val result = tts?.setLanguage(Locale("ru"))
            ready = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            applyVoice()
        }
        onReady(ready)
    }

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        applyVoice()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "virus-preview")
    }

    private fun applyVoice() {
        val engine = tts ?: return
        val voices = engine.voices.orEmpty()
        val russian = voices.filter { it.locale.language == "ru" }
        val genderTerms = when (gender) {
            VoiceGender.FEMALE -> listOf("female", "woman", "alena", "irina")
            VoiceGender.MALE -> listOf("male", "man", "dmitri", "pavel")
        }
        val selected: Voice? = russian.firstOrNull { voice ->
            genderTerms.any { term -> voice.name.lowercase().contains(term) }
        } ?: russian.firstOrNull()
        if (selected != null) engine.voice = selected
        engine.setPitch(style.pitch)
        engine.setSpeechRate(style.rate)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
