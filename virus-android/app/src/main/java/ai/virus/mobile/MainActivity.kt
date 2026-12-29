package ai.virus.mobile

import android.os.Bundle
import android.widget.Toast
import ai.virus.mobile.thermal.ThermalGuard
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import ai.virus.mobile.core.RoomConversationMemory
import ai.virus.mobile.core.VirusCore
import ai.virus.mobile.core.VirusPersonality
import ai.virus.mobile.model.LocalModelInfo
import ai.virus.mobile.model.LocalModelStore
import ai.virus.mobile.voice.VirusVoice
import ai.virus.mobile.voice.VoiceGender
import ai.virus.mobile.voice.VoiceStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var memory: RoomConversationMemory
    private lateinit var core: VirusCore
    private lateinit var modelStore: LocalModelStore
    private lateinit var thermalGuard: ThermalGuard

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memory = RoomConversationMemory(applicationContext)
        core = VirusCore(personality = VirusPersonality.default(), memory = memory)
        modelStore = LocalModelStore(applicationContext)
        thermalGuard = ThermalGuard(applicationContext) { reason ->
            runOnUiThread {
                Toast.makeText(this, "VIRUS: защита от перегрева. $reason", Toast.LENGTH_LONG).show()
            }
        }
        thermalGuard.start()

        setContent {
            var messageCount by remember { mutableIntStateOf(0) }
            var showClearDialog by remember { mutableStateOf(false) }
            var voiceReady by remember { mutableStateOf(false) }
            var selectedStyle by remember { mutableStateOf(VoiceStyle.CYBERPUNK) }
            var selectedGender by remember { mutableStateOf(VoiceGender.FEMALE) }
            var voiceSelectionStatus by remember { mutableStateOf("Проверка доступных русских голосов…") }
            var importedModel by remember { mutableStateOf<LocalModelInfo?>(null) }
            var modelStatus by remember { mutableStateOf("Модель не выбрана. Импортируй GGUF-файл.") }
            var importing by remember { mutableStateOf(false) }
            val voice = remember {
                VirusVoice(applicationContext) { ready -> voiceReady = ready }
            }
            val modelPicker = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    importing = true
                    lifecycleScope.launch {
                        try {
                            val info = withContext(Dispatchers.IO) { modelStore.import(uri) }
                            importedModel = info
                            modelStatus = "Файл проверен по SHA-256. Движок инференса ещё не подключён."
                        } catch (error: Exception) {
                            modelStatus = error.message ?: "Не удалось импортировать модель."
                        } finally {
                            importing = false
                        }
                    }
                }
            }

            DisposableEffect(voice) {
                onDispose { voice.shutdown() }
            }

            LaunchedEffect(Unit) {
                messageCount = memory.count()
                importedModel = withContext(Dispatchers.IO) { modelStore.list().lastOrNull() }
                importedModel?.let {
                    modelStatus = "Модель сохранена локально. Движок инференса ещё не подключён."
                }
            }

            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(text = core.personality.name, style = MaterialTheme.typography.headlineLarge)
                        Text(
                            text = "Локальное ядро VIRUS AI",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            text = "Зашифрованная локальная память: $messageCount сообщений",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        Text("ЛОКАЛЬНАЯ МОДЕЛЬ", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 24.dp))
                        Text(modelStatus, style = MaterialTheme.typography.bodySmall)
                        importedModel?.let { model ->
                            Text("Файл: ${model.displayName}")
                            Text("Размер: ${model.sizeBytes / (1024 * 1024)} МБ")
                            Text("SHA-256: ${model.sha256.take(16)}…")
                        }
                        Button(
                            onClick = { modelPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                            enabled = !importing,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text(if (importing) "Импорт…" else "Выбрать GGUF-модель")
                        }

                        Text(
                            text = "ГОЛОС VIRUS",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 24.dp)
                        )
                        Text("Стиль: ${selectedStyle.title}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoiceStyle.values().forEach { style ->
                                TextButton(onClick = {
                                    selectedStyle = style
                                    voice.style = style
                                }) { Text(style.title) }
                            }
                        }
                        Text("Тембр: ${selectedGender.title}")
                        Text(voiceSelectionStatus, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoiceGender.values().forEach { gender ->
                                TextButton(onClick = {
                                    selectedGender = gender
                                    val available = voice.selectGender(gender)
                                    voiceSelectionStatus = if (available) {
                                        "Выбран голос: ${voice.selectedVoice()}"
                                    } else {
                                        "В Android TTS не найден отдельный русский голос для варианта «${gender.title}». Установи дополнительный голос в настройках синтеза речи Android."
                                    }
                                }) { Text(gender.title) }
                            }
                        }
                        Button(
                            onClick = {
                                voice.style = selectedStyle
                                voice.selectGender(selectedGender)
                                voice.speak("Система VIRUS активна. Я готов к работе.")
                            },
                            enabled = voiceReady,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text(if (voiceReady) "Прослушать голос" else "Загрузка голосового движка…")
                        }
                        Text(
                            text = "Голоса зависят от движка Android; стили меняют высоту и скорость речи.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )

                        Button(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.padding(top = 24.dp)
                        ) {
                            Text("Очистить память")
                        }
                    }
                }
            }

            if (showClearDialog) {
                AlertDialog(
                    onDismissRequest = { showClearDialog = false },
                    title = { Text("Очистить память VIRUS?") },
                    text = { Text("Все сохранённые сообщения будут удалены с этого устройства. Это действие нельзя отменить.") },
                    confirmButton = {
                        TextButton(onClick = {
                            showClearDialog = false
                            lifecycleScope.launch {
                                memory.clear()
                                messageCount = 0
                            }
                        }) { Text("Удалить") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearDialog = false }) { Text("Отмена") }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        if (::thermalGuard.isInitialized) thermalGuard.stop()
        if (::memory.isInitialized) memory.close()
        super.onDestroy()
    }
}
