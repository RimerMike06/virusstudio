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

data class InstalledVoice(val name: String, val locale: String, val quality: Int)

/**
 * Android TTS adapter. It never silently substitutes another gender:
 * if the engine has no identifiable Russian voice for the requested gender,
 * selectGender returns false and the UI can explain the limitation.
 */
class VirusVoice(context: Context, private val onReady: (Boolean) -> Unit = {}) :
    TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    var style: VoiceStyle = VoiceStyle.CYBERPUNK
    var gender: VoiceGender = VoiceGender.FEMALE
        private set
    private var selectedVoiceName: String? = null

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val result = tts?.setLanguage(Locale("ru"))
            ready = result != TextToSpeech.LANG_MISSING_DATA &&
                result != TextToSpeech.LANG_NOT_SUPPORTED
            if (ready) selectGender(gender)
        }
        onReady(ready)
    }

    fun installedRussianVoices(): List<InstalledVoice> =
        tts?.voices.orEmpty()
            .filter { it.locale.language == "ru" }
            .sortedBy { it.name }
            .map { InstalledVoice(it.name, it.locale.toLanguageTag(), it.quality) }

    fun selectGender(requested: VoiceGender): Boolean {
        gender = requested
        val engine = tts ?: return false
        val russian = engine.voices.orEmpty().filter { it.locale.language == "ru" }
        val terms = when (requested) {
            VoiceGender.FEMALE -> listOf("female", "woman", "alena", "irina", "milena")
            VoiceGender.MALE -> listOf("male", "man", "dmitri", "dmitry", "pavel")
        }
        val selected: Voice? = russian.firstOrNull { candidate ->
            terms.any { term -> candidate.name.contains(term, ignoreCase = true) }
        }
        if (selected == null) {
            selectedVoiceName = null
            return false
        }
        engine.voice = selected
        selectedVoiceName = selected.name
        applyStyle()
        return true
    }

    fun selectedVoice(): String? = selectedVoiceName

    fun speak(text: String) {
        if (!ready || text.isBlank()) return
        applyStyle()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "virus-preview")
    }

    private fun applyStyle() {
        val engine = tts ?: return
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
