package ai.virus.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import ai.virus.mobile.voice.VirusVoice
import ai.virus.mobile.voice.VoiceGender
import ai.virus.mobile.voice.VoiceStyle
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var memory: RoomConversationMemory
    private lateinit var core: VirusCore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memory = RoomConversationMemory(applicationContext)
        core = VirusCore(personality = VirusPersonality.default(), memory = memory)

        setContent {
            var messageCount by remember { mutableIntStateOf(0) }
            var showClearDialog by remember { mutableStateOf(false) }
            var voiceReady by remember { mutableStateOf(false) }
            var selectedStyle by remember { mutableStateOf(VoiceStyle.CYBERPUNK) }
            var selectedGender by remember { mutableStateOf(VoiceGender.FEMALE) }
            val voice = remember {
                VirusVoice(applicationContext) { ready -> voiceReady = ready }
            }

            DisposableEffect(voice) {
                onDispose { voice.shutdown() }
            }

            LaunchedEffect(Unit) {
                messageCount = memory.count()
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
                        Text(
                            text = "Локальная языковая модель пока не подключена.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )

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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VoiceGender.values().forEach { gender ->
                                TextButton(onClick = {
                                    selectedGender = gender
                                    voice.gender = gender
                                }) { Text(gender.title) }
                            }
                        }
                        Button(
                            onClick = {
                                voice.style = selectedStyle
                                voice.gender = selectedGender
                                voice.speak("Система VIRUS активна. Я готов к работе.")
                            },
                            enabled = voiceReady,
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text(if (voiceReady) "Прослушать голос" else "Загрузка голосового движка…")
                        }
                        Text(
                            text = "Доступные голоса зависят от движка озвучивания Android. Стиль меняет высоту и скорость речи.",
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
        if (::memory.isInitialized) memory.close()
        super.onDestroy()
    }
}
