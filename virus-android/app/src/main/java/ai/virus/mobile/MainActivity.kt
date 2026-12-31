package ai.virus.mobile

import android.app.ActivityManager
import android.content.Intent
import android.os.BatteryManager
import android.os.PowerManager
import android.content.IntentFilter
import android.os.Debug
import android.os.Build
import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import ai.virus.mobile.core.ConversationMessage
import ai.virus.mobile.core.RoomConversationMemory
import ai.virus.mobile.core.VirusCore
import ai.virus.mobile.core.VirusPersonality
import ai.virus.mobile.model.LlamaCppEngine
import ai.virus.mobile.model.LlamaCppLanguageModel
import ai.virus.mobile.model.LocalModelInfo
import ai.virus.mobile.model.LocalModelStore
import ai.virus.mobile.model.InferenceJournal
import ai.virus.mobile.thermal.ThermalGuard
import ai.virus.mobile.voice.VirusVoice
import ai.virus.mobile.voice.VoiceGender
import ai.virus.mobile.voice.VoiceStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var memory: RoomConversationMemory
    private lateinit var core: VirusCore
    private lateinit var modelStore: LocalModelStore
    private lateinit var thermalGuard: ThermalGuard
    private lateinit var inferenceJournal: InferenceJournal
    @Volatile private var activeLanguageModel: LlamaCppLanguageModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        memory = RoomConversationMemory(applicationContext)
        core = VirusCore(personality = VirusPersonality.default(), memory = memory)
        modelStore = LocalModelStore(applicationContext)
        inferenceJournal = InferenceJournal(applicationContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                activityManager.getHistoricalProcessExitReasons(packageName, 0, 10).forEach { exit ->
                    inferenceJournal.appendProcessExit(
                        exit.timestamp,
                        exit.reason,
                        exit.description,
                        exit.pss,
                        exit.rss,
                        exit.importance
                    )
                }
            }.onFailure { android.util.Log.e("VIRUS-JOURNAL", "Не удалось прочитать историю завершения процесса", it) }
        }
        runCatching { inferenceJournal.recoverInterruptedRun() }
        thermalGuard = ThermalGuard(applicationContext) { reason ->
            activeLanguageModel?.cancel("THERMAL_GUARD")
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching {
                    inferenceJournal.appendEvent("THERMAL_GUARD", "VIRUS", "Отправлена команда остановки генерации: $reason")
                }.onFailure { error ->
                    android.util.Log.e("VIRUS-JOURNAL", "Не удалось записать тепловое событие", error)
                }
            }
            runOnUiThread {
                Toast.makeText(this, "VIRUS: генерация остановлена из-за перегрева. $reason", Toast.LENGTH_LONG).show()
            }
        }
        thermalGuard.start()

        setContent {
            var chat by remember { mutableStateOf<List<ConversationMessage>>(emptyList()) }
            var draft by remember { mutableStateOf("") }
            var sending by remember { mutableStateOf(false) }
            var showClearDialog by remember { mutableStateOf(false) }
            var voiceReady by remember { mutableStateOf(false) }
            var selectedStyle by remember { mutableStateOf(VoiceStyle.CYBERPUNK) }
            var selectedGender by remember { mutableStateOf(VoiceGender.FEMALE) }
            var voiceSelectionStatus by remember { mutableStateOf("Проверка доступных русских голосов…") }
            var nativeModuleStatus by remember { mutableStateOf("Проверка нативного движка…") }
            var voiceModuleStatus by remember { mutableStateOf("Голосовой модуль инициализируется…") }
            var openClModuleStatus by remember { mutableStateOf("Ожидание проверки нативного движка") }
            var cpuModuleStatus by remember { mutableStateOf("CPU backend включён в llama.cpp; резервный запуск пока не проверен") }
            var thermalModuleStatus by remember { mutableStateOf("Термоконтроль запускается…") }
            var autoConnectStatus by remember { mutableStateOf("Автоподключение модулей выполняется…") }
            var importedModel by remember { mutableStateOf<LocalModelInfo?>(null) }
            var modelStatus by remember { mutableStateOf("Модель не выбрана. Импортируй GGUF-файл.") }
            var importing by remember { mutableStateOf(false) }
            var chatStatus by remember { mutableStateOf("Чат готов. Выбери локальную модель для ответов ИИ.") }
            var inferenceStatus by remember { mutableStateOf("Ожидание запроса") }
            var journalStatus by remember { mutableStateOf("Записи производительности хранятся на устройстве.") }
            val listState = rememberLazyListState()
            val voice = remember {
                VirusVoice(applicationContext) { ready -> voiceReady = ready }
            }
            val diagnosticsZipSaver = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/zip")
            ) { uri ->
                if (uri != null) {
                    lifecycleScope.launch {
                        try {
                            val archive = withContext(Dispatchers.IO) { inferenceJournal.createZipArchive() }
                            withContext(Dispatchers.IO) {
                                contentResolver.openOutputStream(uri)?.use { it.write(archive) }
                                    ?: error("Не удалось открыть файл для записи")
                            }
                            journalStatus = "ZIP-архив сохранён (${archive.size / 1024} КБ). Прикрепи его к сообщению."
                        } catch (error: Exception) {
                            journalStatus = "Не удалось сохранить ZIP: ${error.message ?: error.javaClass.simpleName}"
                            android.util.Log.e("VIRUS-JOURNAL", "ZIP export failed", error)
                        }
                    }
                }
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
                            activateModel(info) { status -> modelStatus = status; chatStatus = status }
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

            LaunchedEffect(voiceReady) {
                voiceModuleStatus = if (voiceReady) "Голосовой движок готов" else "Голосовой движок инициализируется"
                if (voiceReady) {
                    val available = voice.selectGender(selectedGender)
                    voiceSelectionStatus = if (available)
                        "Выбран голос: ${voice.selectedVoice()}"
                    else "Установленный TTS не предоставляет отдельный русский голос выбранного тембра."
                }
            }

            LaunchedEffect(Unit) {
                chat = core.history(100)
                importedModel = withContext(Dispatchers.IO) { modelStore.list().maxByOrNull { it.file.lastModified() } }
                importedModel?.let { info ->
                    activateModel(info) { status -> modelStatus = status; chatStatus = status }
                }
                val nativeDiagnostics = withContext(Dispatchers.IO) {
                    runCatching {
                        val engine = LlamaCppEngine()
                        engine.version() to engine.status()
                    }.getOrNull()
                }
                if (nativeDiagnostics != null) {
                    nativeModuleStatus = nativeDiagnostics.first
                    openClModuleStatus = nativeDiagnostics.second
                } else {
                    nativeModuleStatus = "Нативный движок недоступен"
                    openClModuleStatus = "GPU runtime не инициализирован"
                }
                cpuModuleStatus = "CPU backend включён; фактическое распределение операций определяется llama.cpp"
                thermalModuleStatus = "Термоконтроль активен; Android Thermal API и температура батареи отслеживаются"
                autoConnectStatus = if (importedModel != null) "Автоподключение завершено: выбрана последняя импортированная модель" else "Автоподключение завершено: ожидается импорт GGUF-модели"
            }

            LaunchedEffect(sending) {
                var lastPersistedNativeStatus = ""
                var lastHeartbeat = 0L
                while (sending) {
                    val nativeStatus = activeLanguageModel?.diagnosticStatus() ?: "Модель не подключена"
                    val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                    val memoryInfo = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
                    val processMemory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
                    val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    val batteryTempTenths = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
                    val batteryTemp = if (batteryTempTenths >= 0) "${batteryTempTenths / 10f} °C" else "н/д"
                    val powerManager = getSystemService(POWER_SERVICE) as PowerManager
                    val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) powerManager.currentThermalStatus else -1
                    val current = "$nativeStatus · RAM доступно ${memoryInfo.availMem / (1024 * 1024)} МБ · PSS ${processMemory.totalPss} КБ · native heap ${Debug.getNativeHeapAllocatedSize() / (1024 * 1024)} МБ · батарея $batteryTemp · thermalStatus=$thermalStatus · lowMemory=${memoryInfo.lowMemory}"
                    inferenceStatus = current
                    val now = android.os.SystemClock.elapsedRealtime()
                    // Telemetry values change continuously; only native phase changes bypass the 5-second heartbeat.
                    if (nativeStatus != lastPersistedNativeStatus || now - lastHeartbeat >= 5_000L) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                inferenceJournal.appendEvent("PROGRESS", importedModel?.displayName ?: "Локальная модель", current)
                            }.onFailure {
                                android.util.Log.e("VIRUS-JOURNAL", "Не удалось записать heartbeat", it)
                            }
                        }
                        lastPersistedNativeStatus = nativeStatus
                        lastHeartbeat = now
                    }
                    delay(500)
                }
                inferenceStatus = activeLanguageModel?.diagnosticStatus() ?: "Модель не подключена"
            }

            LaunchedEffect(chat.size) {
                if (chat.isNotEmpty()) listState.animateScrollToItem(chat.lastIndex)
            }

            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(core.personality.name, style = MaterialTheme.typography.headlineLarge)
                        Text("Локальное ядро VIRUS AI", style = MaterialTheme.typography.titleMedium)
                        Text(chatStatus, style = MaterialTheme.typography.bodySmall)
                        Text("ДИАГНОСТИКА: $inferenceStatus", style = MaterialTheme.typography.bodySmall)
                        Text("АВТОПОДКЛЮЧЕНИЕ: $autoConnectStatus", style = MaterialTheme.typography.bodySmall)
                        Text("Нативный движок: $nativeModuleStatus", style = MaterialTheme.typography.bodySmall)
                        Text("GPU / OpenCL + Vulkan: $openClModuleStatus", style = MaterialTheme.typography.bodySmall)
                        Text("CPU: $cpuModuleStatus", style = MaterialTheme.typography.bodySmall)
                        Text("Голос: $voiceModuleStatus", style = MaterialTheme.typography.bodySmall)
                        Text("Термоконтроль: $thermalModuleStatus", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                diagnosticsZipSaver.launch("virus-diagnostics-${System.currentTimeMillis()}.zip")
                            }) { Text("Сохранить ZIP") }
                            TextButton(onClick = {
                                val report = inferenceJournal.read()
                                if (report.isBlank()) {
                                    journalStatus = "Пока нет записей производительности."
                                } else {
                                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("VIRUS inference journal", report))
                                    journalStatus = "Дневник скопирован. Можно вставить его в сообщение."
                                }
                            }) { Text("Скопировать дневник") }
                            TextButton(onClick = {
                                inferenceJournal.clear()
                                journalStatus = "Дневник очищен."
                            }) { Text("Очистить") }
                        }
                        Text(journalStatus, style = MaterialTheme.typography.bodySmall)

                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(chat, key = { it.id }) { message ->
                                val speaker = if (message.role.name == "USER") "Ты" else "VIRUS"
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (message.role.name == "USER")
                                        MaterialTheme.colorScheme.secondaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(speaker, style = MaterialTheme.typography.labelMedium)
                                        Text(message.text, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Сообщение VIRUS") },
                            enabled = !sending,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
                        )
                        Button(
                            onClick = {
                                if (sending) {
                                    activeLanguageModel?.cancel("USER_BUTTON")
                                    lifecycleScope.launch(Dispatchers.IO) {
                                        runCatching { inferenceJournal.appendEvent("CANCEL_REQUEST", importedModel?.displayName ?: "Локальная модель", "Источник=USER_BUTTON") }
                                    }
                                    chatStatus = "Останавливаю генерацию…"
                                } else {
                                    val message = draft
                                    if (message.isNotBlank()) {
                                        sending = true
                                        lifecycleScope.launch {
                                            val modelName = importedModel?.displayName ?: "Локальная модель"
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    inferenceJournal.appendEvent("RUN_START", modelName, "Запрос принят приложением; ожидается начало обработки.")
                                                }
                                                val answer = core.send(message)
                                                chat = core.history(100)
                                                chatStatus = if (core.hasModel()) "Локальная модель ответила." else answer
                                                val finalDiagnostic = activeLanguageModel?.diagnosticStatus() ?: "Диагностика недоступна"
                                                withContext(Dispatchers.IO) {
                                                    inferenceJournal.appendEvent(
                                                        "RUN_FINISH",
                                                        modelName,
                                                        if (core.hasModel()) "SUCCESS · $finalDiagnostic" else "NO_MODEL · $finalDiagnostic"
                                                    )
                                                }
                                                journalStatus = "Результат запроса добавлен в дневник."
                                                if (core.hasModel()) voice.speak(answer)
                                                draft = ""
                                            } catch (error: Exception) {
                                                chatStatus = "Генерация завершилась: ${error.message ?: "ошибка"}"
                                                val finalDiagnostic = activeLanguageModel?.diagnosticStatus() ?: "Диагностика недоступна"
                                                withContext(Dispatchers.IO) { inferenceJournal.appendEvent("RUN_ERROR", modelName, "ERROR: ${error.message ?: "unknown"} · $finalDiagnostic") }
                                                journalStatus = "Ошибка также записана в дневник."
                                                chat = core.history(100)
                                            } finally {
                                                sending = false
                                            }
                                        }
                                    }
                                }
                            },
                            enabled = sending || draft.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (sending) "Остановить генерацию" else "Отправить") }

                        Text("МОДЕЛЬ", style = MaterialTheme.typography.titleMedium)
                        Text(modelStatus, style = MaterialTheme.typography.bodySmall)
                        importedModel?.let { model ->
                            Text("${model.displayName} · ${model.sizeBytes / (1024 * 1024)} МБ")
                            Text("SHA-256: ${model.sha256.take(16)}…", style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = { modelPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                            enabled = !importing,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (importing) "Импорт…" else "Выбрать GGUF-модель") }

                        Text("ГОЛОС VIRUS", style = MaterialTheme.typography.titleMedium)
                        Text("Стиль: ${selectedStyle.title} · Тембр: ${selectedGender.title}")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            VoiceStyle.values().forEach { style ->
                                TextButton(onClick = {
                                    selectedStyle = style
                                    voice.style = style
                                }) { Text(style.title) }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            VoiceGender.values().forEach { gender ->
                                TextButton(onClick = {
                                    val available = voice.selectGender(gender)
                                    if (available) {
                                        selectedGender = gender
                                        voiceSelectionStatus = "Выбран голос: ${voice.selectedVoice()}"
                                    } else {
                                        voiceSelectionStatus = "Установленный TTS не предоставляет отдельный русский голос этого тембра."
                                    }
                                }) { Text(gender.title) }
                            }
                        }
                        Text(voiceSelectionStatus, style = MaterialTheme.typography.bodySmall)
                        Button(
                            onClick = {
                                voice.style = selectedStyle
                                voice.selectGender(selectedGender)
                                voice.speak("Система VIRUS активна. Я готов к работе.")
                            },
                            enabled = voiceReady,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (voiceReady) "Прослушать голос" else "Загрузка голосового движка…") }

                        Button(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Очистить память") }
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
                                chat = emptyList()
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

    private suspend fun activateModel(info: LocalModelInfo, report: (String) -> Unit) {
        report("Загрузка модели в оперативную память…")
        try {
            activeLanguageModel?.unload()
            val candidate = LlamaCppLanguageModel(LlamaCppEngine(), info)
            candidate.load()
            activeLanguageModel = candidate
            core.setModel(candidate)
            report("Модель загружена и подключена: ${info.displayName}")
        } catch (error: Throwable) {
            core.setModel(null)
            activeLanguageModel = null
            report("Не удалось загрузить модель: ${error.message ?: error.javaClass.simpleName}")
        }
    }

    override fun onDestroy() {
        // A configuration change (rotation, theme/window recreation, etc.) destroys
        // this Activity instance but must not cancel inference or unload the process-
        // wide native model. A replacement Activity can reattach to the same model.
        val changingConfigurations = isChangingConfigurations
        val finishing = isFinishing
        android.util.Log.i(
            "VIRUS-LIFECYCLE",
            "onDestroy: changingConfigurations=$changingConfigurations finishing=$finishing"
        )
        if (::thermalGuard.isInitialized) thermalGuard.stop()
        if (finishing && !changingConfigurations) {
            activeLanguageModel?.cancel("ACTIVITY_FINISH")
            if (::inferenceJournal.isInitialized) {
                runCatching {
                    inferenceJournal.appendEvent(
                        "ACTIVITY_FINISH",
                        "VIRUS",
                        "Activity завершает задачу; отправлен cancel source=ACTIVITY_FINISH"
                    )
                }
            }
            val modelToClose = activeLanguageModel
            if (modelToClose != null) {
                Thread({
                    runCatching { modelToClose.shutdown() }
                }, "virus-model-shutdown").start()
            }
        } else {
            android.util.Log.i(
                "VIRUS-LIFECYCLE",
                "Retaining native model during Activity recreation; inference is not cancelled"
            )
        }
        if (::memory.isInitialized) memory.close()
        super.onDestroy()
    }
}
