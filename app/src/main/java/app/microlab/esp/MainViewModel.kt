package app.microlab.esp

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.microlab.esp.data.ActivityItem
import app.microlab.esp.data.Project
import app.microlab.esp.data.ProjectDevice
import app.microlab.esp.data.ProjectFile
import app.microlab.esp.data.ProjectStore
import app.microlab.esp.data.Templates
import app.microlab.esp.diag.DiagnosticFilter
import app.microlab.esp.diag.Diagnostics
import app.microlab.esp.diag.LogEntry
import app.microlab.esp.esp.BoardInfo
import app.microlab.esp.esp.EsptoolFlasher
import app.microlab.esp.esp.ExecResult
import app.microlab.esp.esp.FlasherException
import app.microlab.esp.esp.MicroPythonClient
import app.microlab.esp.esp.RemoteFile
import app.microlab.esp.esp.SerialSession
import app.microlab.esp.ui.BoardOutput
import app.microlab.esp.ui.BoardStage
import app.microlab.esp.ui.BoardUi
import app.microlab.esp.ui.FirmwareInfo
import app.microlab.esp.ui.FlashPhase
import app.microlab.esp.ui.FlashState
import app.microlab.esp.ui.ProjectRunState
import app.microlab.esp.usb.CdcAcmSerial
import app.microlab.esp.usb.PortInfo
import app.microlab.esp.usb.UsbPorts
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private val usbManager = application.getSystemService(Context.USB_SERVICE) as UsbManager
    private val store = ProjectStore(application)

    // ---------------------------------------------------------------- Estado

    private val _ports = MutableStateFlow<List<PortInfo>>(emptyList())
    val ports: StateFlow<List<PortInfo>> = _ports.asStateFlow()

    private val _boards = MutableStateFlow<Map<String, BoardUi>>(LinkedHashMap())
    val boards: StateFlow<Map<String, BoardUi>> = _boards.asStateFlow()

    private val _selectedBoardKey = MutableStateFlow<String?>(null)
    val selectedBoardKey: StateFlow<String?> = _selectedBoardKey.asStateFlow()

    private val _consoleText = MutableStateFlow("")
    val consoleText: StateFlow<String> = _consoleText.asStateFlow()

    private val _flash = MutableStateFlow(FlashState())
    val flash: StateFlow<FlashState> = _flash.asStateFlow()

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _projectRuns = MutableStateFlow<Map<String, ProjectRunState>>(emptyMap())
    val projectRuns: StateFlow<Map<String, ProjectRunState>> = _projectRuns.asStateFlow()

    private val _activities = MutableStateFlow<List<ActivityItem>>(emptyList())
    val activities: StateFlow<List<ActivityItem>> = _activities.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages

    val diagnostics: StateFlow<List<LogEntry>> = Diagnostics.entries

    val officialFirmware: FirmwareInfo = FirmwareInfo()

    // ---------------------------------------------------------------- Interno

    private val sessions = mutableMapOf<String, SerialSession>()
    private val terminalJobs = mutableMapOf<String, Job>()
    private val terminalBuffers = mutableMapOf<String, StringBuilder>()
    private val autoReconnectKeys = mutableSetOf<String>()
    private val connectingKeys = mutableSetOf<String>()
    private val permissionWaiters = ConcurrentHashMap<Int, CompletableDeferred<Boolean>>()

    private val runJobs = mutableMapOf<String, Job>()
    private val cancelFlags = mutableMapOf<String, AtomicBoolean>()
    private val runTargetKeys = mutableMapOf<String, List<String>>()

    private var flashJob: Job? = null
    private var cachedFirmware: ByteArray? = null

    private var persistJob: Job? = null
    private val activityIds = AtomicLong(0)
    private var lastPortSignature: String? = null

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_USB_PERMISSION -> {
                    val device = intent.usbDeviceExtra()
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (device != null) {
                        Diagnostics.info(
                            "USB",
                            "Permissão USB ${if (granted) "concedida" else "negada"} para ${deviceLabel(device)}",
                            details = deviceDescription(device),
                        )
                        permissionWaiters.remove(device.deviceId)?.complete(granted)
                    } else {
                        Diagnostics.warn("USB", "Resultado de permissão USB recebido sem dispositivo.")
                    }
                    refreshPorts()
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    val device = intent.usbDeviceExtra()
                    Diagnostics.info(
                        "USB",
                        "Dispositivo USB conectado${device?.let { ": ${deviceLabel(it)}" } ?: ""}",
                        details = device?.let { deviceDescription(it) },
                    )
                    refreshPorts()
                    viewModelScope.launch {
                        delay(300)
                        refreshPorts()
                    }
                }
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = intent.usbDeviceExtra()
                    Diagnostics.info(
                        "USB",
                        "Dispositivo USB removido${device?.let { ": ${deviceLabel(it)}" } ?: ""}",
                        details = device?.let { deviceDescription(it) },
                    )
                    refreshPorts()
                    viewModelScope.launch {
                        delay(300)
                        refreshPorts()
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(app, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        loadProjects()
        refreshPorts()
        Diagnostics.info(
            "APP",
            "Controlador iniciado: ${_ports.value.size} porta(s) compatível(is), ${_projects.value.size} projeto(s).",
        )
    }

    override fun onCleared() {
        Diagnostics.info("APP", "Controlador encerrado.")
        runCatching { store.save(_projects.value) }
        runCatching { app.unregisterReceiver(usbReceiver) }
        flashJob?.cancel()
        runJobs.values.forEach { it.cancel() }
        sessions.values.forEach { runCatching { it.close() } }
        sessions.clear()
        super.onCleared()
    }

    // ---------------------------------------------------------------- USB

    fun refreshPorts() {
        val currentPorts = try {
            usbManager.deviceList.values
                .filter { UsbPorts.isCompatible(it) }
                .map { UsbPorts.toPortInfo(usbManager, it) }
                .sortedWith(compareBy<PortInfo> { !it.isNativeEsp }.thenBy { it.label }.thenBy { it.serial ?: "" })
        } catch (e: Exception) {
            Diagnostics.error("USB", "Falha ao enumerar dispositivos USB: ${e.message}", e)
            emptyList()
        }
        _ports.value = currentPorts
        val signature = currentPorts.joinToString("|") {
            "${it.key}:${it.deviceId}:${it.hasPermission}:${UsbPorts.hexId(it.vendorId, it.productId)}:${it.serial ?: "-"}"
        }
        if (signature != lastPortSignature) {
            lastPortSignature = signature
            Diagnostics.info(
                "USB",
                "Portas compatíveis atualizadas: ${currentPorts.size}",
                details = if (currentPorts.isEmpty()) "(nenhuma)" else currentPorts.joinToString("\n") { p ->
                    "${p.label} ${UsbPorts.hexId(p.vendorId, p.productId)} deviceId=${p.deviceId} key=${p.key} serial=${p.serial ?: "-"} permissão=${p.hasPermission}"
                },
            )
        }
        val portKeys = currentPorts.map { it.key }.toSet()

        // Fecha sessões e remove placas que sumiram.
        val removedKeys = _boards.value.keys.filter { it !in portKeys }
        for (key in removedKeys) {
            terminalJobs.remove(key)?.cancel()
            sessions.remove(key)?.let { runCatching { it.close() } }
            _boards.update { cur -> LinkedHashMap(cur).apply { remove(key) } }
        }

        // Adiciona/atualiza as placas presentes.
        _boards.update { cur ->
            val next = LinkedHashMap(cur)
            for (port in currentPorts) {
                val existing = next[port.key]
                next[port.key] = if (existing == null) {
                    port.toBoardUi()
                } else {
                    existing.copy(
                        title = port.label,
                        serial = port.serial,
                        vendorId = port.vendorId,
                        productId = port.productId,
                        hasPermission = port.hasPermission,
                        isNativeEsp = port.isNativeEsp,
                    )
                }
            }
            next
        }

        // Corrige a seleção do console.
        val selected = _selectedBoardKey.value
        if (selected == null || selected !in portKeys) {
            val fallback = currentPorts.firstOrNull { _boards.value[it.key]?.isConnected == true }?.key
                ?: currentPorts.firstOrNull()?.key
            selectBoardInternal(fallback)
        }

        // Reconecta automaticamente placas que já estavam em uso.
        if (!_flash.value.active) {
            for (port in currentPorts) {
                val board = _boards.value[port.key]
                if (port.hasPermission &&
                    port.key in autoReconnectKeys &&
                    sessions[port.key] == null &&
                    port.key !in connectingKeys &&
                    board?.stage != BoardStage.CONNECTING
                ) {
                    viewModelScope.launch { connectPort(port) }
                }
            }
        }
    }

    fun connect(port: PortInfo) {
        viewModelScope.launch { connectPort(port) }
    }

    fun disconnect(key: String) {
        Diagnostics.info("CONEXÃO", "Desconectando placa manualmente.", details = "key=$key")
        autoReconnectKeys.remove(key)
        connectingKeys.remove(key)
        terminalJobs.remove(key)?.cancel()
        sessions.remove(key)?.let { runCatching { it.close() } }
        updateBoard(key) {
            it.copy(stage = BoardStage.DISCONNECTED, info = null, message = null, files = emptyList(), filesError = null)
        }
    }

    private suspend fun awaitPermission(device: UsbDevice, timeoutMs: Long = 120_000): Boolean {
        if (usbManager.hasPermission(device)) return true
        val deferred = CompletableDeferred<Boolean>()
        permissionWaiters[device.deviceId] = deferred
        Diagnostics.info("USB", "Solicitando permissão USB para ${deviceLabel(device)}…", details = deviceDescription(device))
        var timedOut = false
        val granted = try {
            withTimeoutOrNull(timeoutMs) {
                val intent = Intent(ACTION_USB_PERMISSION).apply { setPackage(app.packageName) }
                val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE
                val pendingIntent = android.app.PendingIntent.getBroadcast(app, device.deviceId, intent, flags)
                try {
                    usbManager.requestPermission(device, pendingIntent)
                } catch (e: Exception) {
                    Diagnostics.error("USB", "Falha ao abrir a janela de permissão USB: ${e.message}", e, details = deviceDescription(device))
                    return@withTimeoutOrNull false
                }
                deferred.await()
            } ?: false.also { timedOut = true }
        } finally {
            permissionWaiters.remove(device.deviceId)
        }
        if (timedOut) {
            Diagnostics.warn("USB", "Tempo esgotado aguardando a permissão USB (${timeoutMs / 1000}s).", details = deviceDescription(device))
        }
        if (granted) refreshPorts()
        return granted
    }

    private suspend fun connectPort(initialPort: PortInfo): Boolean {
        Diagnostics.info(
            "CONEXÃO",
            "Iniciando conexão com ${initialPort.label} (${UsbPorts.hexId(initialPort.vendorId, initialPort.productId)})…",
            details = "key=${initialPort.key} deviceId=${initialPort.deviceId} permissão=${initialPort.hasPermission}",
        )
        if (!usbManager.hasPermission(initialPort.device)) {
            updateBoard(initialPort.key) { it.copy(stage = BoardStage.CONNECTING, message = "Aguardando permissão USB…") }
            if (!awaitPermission(initialPort.device)) {
                Diagnostics.error("CONEXÃO", "Permissão USB negada para ${initialPort.label}.", details = deviceDescription(initialPort.device))
                updateBoard(initialPort.key) {
                    it.copy(stage = BoardStage.ERROR, message = "Permissão USB negada.")
                }
                toast("Permissão USB negada.")
                return false
            }
        }

        val port = UsbPorts.toPortInfo(usbManager, initialPort.device)
        val key = port.key
        if (sessions[key]?.isOpen() == true) return true
        if (!connectingKeys.add(key)) return false

        updateBoard(key) {
            it.copy(stage = BoardStage.CONNECTING, message = "Abrindo USB…", info = null, filesError = null)
        }
        try {
            val serial = CdcAcmSerial(usbManager, port.device)
            if (!serial.open(115200)) {
                Diagnostics.error(
                    "CONEXÃO",
                    "Falha ao abrir a porta CDC-ACM de ${port.label}.",
                    details = "key=$key interfaces=${port.device.interfaceCount} " + deviceDescription(port.device),
                )
                updateBoard(key) {
                    it.copy(stage = BoardStage.ERROR, message = "Não foi possível abrir a porta USB. Desconecte e reconecte a placa.")
                }
                addActivity("Falha ao abrir ${port.label}", isError = true)
                return false
            }
            val session = SerialSession(key, serial)
            sessions[key] = session
            autoReconnectKeys += key
            terminalJobs.remove(key)?.cancel()
            terminalJobs[key] = collectTerminal(key, session)
            Diagnostics.info("CONEXÃO", "Porta USB aberta para ${port.label}.", details = "key=$key deviceId=${port.deviceId}")
            updateBoard(key) { it.copy(stage = BoardStage.CONNECTED, info = null, message = "Detectando MicroPython…") }

            val probeStarted = System.nanoTime()
            val probeOutcome = withContext(Dispatchers.IO) {
                runCatching { MicroPythonClient.probeWithError(session) }
            }
            val probeMs = (System.nanoTime() - probeStarted) / 1_000_000L
            if (sessions[key] !== session) return false
            val info = probeOutcome.getOrNull()?.first
            val probeResult = probeOutcome.getOrNull()?.second
            val probeFailure = probeOutcome.exceptionOrNull()?.let { "Exceção no probe: ${it.message}" }
                ?: probeResult?.let { describeExecFailure(it) }

            updateBoard(key) {
                it.copy(
                    stage = BoardStage.CONNECTED,
                    info = info,
                    message = if (info != null) "MicroPython pronto" else "Conectada — MicroPython não detectado. Grave o firmware.",
                )
            }
            if (info != null) {
                Diagnostics.info(
                    "REPL",
                    "MicroPython detectado em ${port.label}: ${info.microPythonVersion} (${info.board}).",
                    details = "tempo=${probeMs}ms id=${info.uniqueId} freq=${info.freqHz} memLivre=${info.freeMem} impl=${info.implementation}",
                )
                addActivity("${port.label} conectada • ${info.microPythonVersion}")
                refreshBoardFiles(key)
            } else {
                Diagnostics.warn(
                    "REPL",
                    "Placa ${port.label} conectada, mas o MicroPython não respondeu ao probe.",
                    details = "tempo=${probeMs}ms motivo=${probeFailure ?: "Raw REPL sem resposta"}\n" +
                        probeResult?.let { "stdout:\n${it.stdout.take(1500)}\nstderr:\n${it.stderr.take(1500)}" }.orEmpty(),
                )
                addActivity("${port.label} conectada (sem resposta do MicroPython)")
            }
            return true
        } catch (e: Exception) {
            Diagnostics.error("CONEXÃO", "Erro ao conectar com ${port.label}: ${e.message}", e, details = "key=$key")
            updateBoard(key) {
                it.copy(stage = BoardStage.ERROR, message = e.message ?: "Erro ao conectar à placa.")
            }
            return false
        } finally {
            connectingKeys.remove(key)
        }
    }

    private fun collectTerminal(key: String, session: SerialSession): Job =
        viewModelScope.launch {
            session.terminal.collect { data -> appendTerminal(key, data) }
        }

    private fun updateBoard(key: String, transform: (BoardUi) -> BoardUi) {
        _boards.update { current ->
            val next = LinkedHashMap(current)
            val existing = next[key] ?: _ports.value.firstOrNull { it.key == key }?.toBoardUi()
            if (existing != null) next[key] = transform(existing)
            next
        }
    }

    private fun PortInfo.toBoardUi(): BoardUi = BoardUi(
        key = key,
        title = label,
        serial = serial,
        vendorId = vendorId,
        productId = productId,
        hasPermission = hasPermission,
        isNativeEsp = isNativeEsp,
    )

    // ---------------------------------------------------------------- Console

    fun selectBoard(key: String?) {
        selectBoardInternal(key)
    }

    private fun selectBoardInternal(key: String?) {
        _selectedBoardKey.value = key
        _consoleText.value = key?.let { terminalBuffers[it]?.toString() }.orEmpty()
    }

    private fun appendTerminal(key: String, data: ByteArray) {
        val text = normalizeTerminal(String(data, Charsets.UTF_8))
        if (text.isEmpty()) return
        val sb = terminalBuffers.getOrPut(key) { StringBuilder() }
        sb.append(text)
        if (sb.length > MAX_TERMINAL_CHARS) {
            sb.delete(0, sb.length - (MAX_TERMINAL_CHARS - 10_000))
        }
        if (_selectedBoardKey.value == key) _consoleText.value = sb.toString()
    }

    private fun normalizeTerminal(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i++
                    out.append('\n')
                }
                c == '\b' -> if (out.isNotEmpty() && out.last() != '\n') out.deleteCharAt(out.length - 1)
                c == '\u0000' -> Unit
                c.code < 0x20 && c != '\n' && c != '\t' -> Unit
                c.code == 0x7F -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    fun sendConsole(text: String, newline: Boolean = true) {
        val key = _selectedBoardKey.value
        val session = key?.let { sessions[it] }
        if (session == null || !session.isOpen()) {
            toast("Conecte uma placa primeiro.")
            return
        }
        val payload = (text + if (newline) "\r" else "").toByteArray(Charsets.UTF_8)
        viewModelScope.launch(Dispatchers.IO) { session.write(payload) }
    }

    fun sendConsoleByte(value: Int) {
        val session = _selectedBoardKey.value?.let { sessions[it] }
        if (session == null || !session.isOpen()) {
            toast("Conecte uma placa primeiro.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) { session.writeByte(value) }
    }

    fun softRebootSelected() {
        val key = _selectedBoardKey.value
        val session = key?.let { sessions[it] }
        if (session == null || !session.isOpen()) {
            toast("Conecte uma placa primeiro.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { MicroPythonClient.softReboot(session) }
                .onSuccess { Diagnostics.info("CONSOLE", "Soft reboot enviado para a placa selecionada.", details = "key=$key") }
                .onFailure {
                    Diagnostics.warn("CONSOLE", "Falha ao enviar soft reboot: ${it.message}", it, details = "key=$key")
                }
        }
    }

    fun clearConsole() {
        val key = _selectedBoardKey.value
        if (key != null) terminalBuffers[key] = StringBuilder()
        _consoleText.value = ""
    }

    // ---------------------------------------------------------------- Firmware

    suspend fun loadOfficialFirmware(): ByteArray = withContext(Dispatchers.IO) {
        cachedFirmware ?: app.assets.open("firmware/micropython_esp32c3.bin").use { it.readBytes() }.also {
            cachedFirmware = it
        }
    }

    fun startOfficialFlash(port: PortInfo, skipReset: Boolean = false) {
        if (!beginFlash(port, officialFirmware.fileName, officialFirmware.version)) return
        Diagnostics.info(
            "FLASH",
            "Gravação oficial solicitada para ${port.label} (${UsbPorts.hexId(port.vendorId, port.productId)}).",
            details = "firmware=${officialFirmware.fileName} versão=${officialFirmware.version} sha256=${officialFirmware.sha256} skipReset=$skipReset key=${port.key} deviceId=${port.deviceId} permissão=${port.hasPermission}",
        )
        flashJob = viewModelScope.launch {
            try {
                val bytes = loadOfficialFirmware()
                Diagnostics.info("FLASH", "Firmware oficial carregado do APK (${bytes.size} bytes).")
                runFlash(port, bytes, skipReset)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishFlashError(e.message ?: "Não foi possível carregar o firmware oficial.", e)
            }
        }
    }

    fun startCustomFlash(port: PortInfo, firmware: ByteArray, fileName: String, skipReset: Boolean = false) {
        if (firmware.isEmpty()) {
            Diagnostics.warn("FLASH", "Tentativa de gravar firmware personalizado vazio: $fileName")
            toast("O arquivo de firmware está vazio.")
            return
        }
        if (!beginFlash(port, fileName, "Firmware personalizado")) return
        Diagnostics.info(
            "FLASH",
            "Gravação personalizada solicitada para ${port.label}.",
            details = "arquivo=$fileName tamanho=${firmware.size} bytes primeiroByte=0x%02X skipReset=$skipReset key=${port.key} deviceId=${port.deviceId}".format(firmware[0].toInt() and 0xFF),
        )
        flashJob = viewModelScope.launch {
            runFlash(port, firmware, skipReset)
        }
    }

    private fun beginFlash(port: PortInfo, fileName: String, versionLabel: String): Boolean {
        if (_flash.value.active || flashJob?.isActive == true) {
            Diagnostics.warn("FLASH", "Nova gravação ignorada: já existe uma gravação em andamento (fase=${_flash.value.phase}).")
            toast("Já existe uma gravação em andamento.")
            return false
        }
        _flash.value = FlashState(
            active = true,
            targetKey = port.key,
            targetLabel = port.label,
            phase = FlashPhase.PREPARING,
            message = "Preparando gravação…",
            firmwareName = fileName,
            firmwareVersion = versionLabel,
            indeterminate = true,
        )
        return true
    }

    private fun flashLog(message: String) {
        val line = "${stamp()}  $message"
        _flash.update { state ->
            state.copy(log = (state.log + line).takeLast(80))
        }
        Diagnostics.info("FLASH", message)
    }

    private fun setFlashPhase(
        phase: FlashPhase,
        message: String,
        indeterminate: Boolean = true,
        progress: Float = 0f,
    ) {
        Diagnostics.info("FLASH", "Etapa ${phase.name}: $message", details = "progresso=${(progress * 100).toInt()}% indeterminado=$indeterminate")
        _flash.update {
            it.copy(phase = phase, message = message, indeterminate = indeterminate, progress = progress, error = null)
        }
    }

    private fun finishFlashError(message: String, cause: Throwable? = null) {
        val previous = _flash.value
        _flash.update {
            it.copy(active = false, phase = FlashPhase.FAILED, error = message, message = "Gravação não concluída")
        }
        Diagnostics.error(
            tag = "FLASH",
            message = "Falha ao gravar firmware: $message",
            throwable = cause,
            details = buildString {
                appendLine("Fase anterior: ${previous.phase}; firmware=${previous.firmwareName}; versão=${previous.firmwareVersion}")
                appendLine("Alvo: ${previous.targetLabel ?: "-"} key=${previous.targetKey ?: "-"}")
                appendLine("Últimas linhas do log de gravação:")
                append(previous.log.takeLast(15).joinToString("\n").ifBlank { "(vazio)" })
            },
        )
        addActivity("Falha ao gravar firmware: $message", isError = true)
        refreshPorts()
    }

    private fun currentCompatibleDevices(): List<UsbDevice> =
        runCatching { usbManager.deviceList.values.filter { UsbPorts.isCompatible(it) } }.getOrDefault(emptyList())

    private suspend fun waitForDetach(deviceId: Int, timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            if (usbManager.deviceList.values.none { it.deviceId == deviceId }) return true
            delay(80)
        }
        return false
    }

    private suspend fun waitForReattach(others: Set<Int>, targetSerial: String?, timeoutMs: Long): UsbDevice? {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            val candidates = currentCompatibleDevices().filter { it.deviceId !in others }
            if (candidates.isNotEmpty()) {
                val match = candidates.firstOrNull { dev ->
                    val serial = UsbPorts.serialOf(dev)
                    targetSerial == null || serial == null || serial == targetSerial
                } ?: candidates.first()
                return match
            }
            delay(120)
        }
        return null
    }

    private suspend fun runFlash(initialPort: PortInfo, firmware: ByteArray, skipReset: Boolean) {
        val initialOtherIds = currentCompatibleDevices()
            .filter { it.deviceId != initialPort.deviceId }
            .map { it.deviceId }
            .toSet()
        var targetSerial = UsbPorts.serialOf(initialPort.device)
        var bootDevice: UsbDevice? = null
        Diagnostics.info(
            "FLASH",
            "Iniciando sequência de gravação.",
            details = "alvo=${initialPort.label} key=${initialPort.key} deviceId=${initialPort.deviceId} firmware=${firmware.size} bytes skipReset=$skipReset serial=${targetSerial ?: "-"} outrosDeviceIds=$initialOtherIds",
        )

        try {
            if (!skipReset) {
                if (!usbManager.hasPermission(initialPort.device)) {
                    setFlashPhase(FlashPhase.WAITING_PERMISSION, "Autorize o acesso USB à placa na janela do Android…")
                    if (!awaitPermission(initialPort.device)) throw FlasherException("Permissão USB negada.")
                }
                targetSerial = UsbPorts.serialOf(initialPort.device) ?: targetSerial
                refreshPorts()
                val keyNow = UsbPorts.stableKey(initialPort.device)
                _flash.update { it.copy(targetKey = keyNow) }

                flashLog("Reiniciando a placa em modo bootloader…")
                setFlashPhase(FlashPhase.PREPARING, "Reiniciando a placa em modo bootloader…")

                val existing = sessions.remove(keyNow)
                val resetSerial: CdcAcmSerial
                if (existing != null) {
                    terminalJobs.remove(keyNow)?.cancel()
                    resetSerial = existing.serial
                } else {
                    resetSerial = CdcAcmSerial(usbManager, initialPort.device)
                    if (!withContext(Dispatchers.IO) { resetSerial.open(115200) }) {
                        throw FlasherException("Não foi possível abrir a USB para reiniciar a placa.")
                    }
                }
                updateBoard(keyNow) {
                    it.copy(stage = BoardStage.DISCONNECTED, info = null, message = "Entrando em modo bootloader…")
                }
                try {
                    withContext(Dispatchers.IO) { EsptoolFlasher.sendBootloaderReset(resetSerial) }
                } finally {
                    if (existing != null) {
                        runCatching { existing.close() }
                    } else {
                        runCatching { resetSerial.close() }
                    }
                }

                setFlashPhase(FlashPhase.WAITING_BOOTLOADER, "Aguardando a placa reiniciar em modo bootloader…")
                waitForDetach(initialPort.device.deviceId, 2500)
                val reattached = waitForReattach(initialOtherIds, targetSerial, 12_000)
                    ?: throw FlasherException(
                        "A placa não reapareceu em modo bootloader. " +
                            "Desconecte e reconecte o cabo USB (ou segure BOOT, toque em RESET, solte BOOT) e tente novamente."
                    )
                bootDevice = reattached
            } else {
                bootDevice = currentCompatibleDevices().firstOrNull { it.deviceId == initialPort.deviceId }
                    ?: initialPort.device
            }

            val boot = bootDevice ?: throw FlasherException("Placa não encontrada em modo bootloader.")
            if (!usbManager.hasPermission(boot)) {
                setFlashPhase(FlashPhase.WAITING_PERMISSION, "Autorize a placa em modo bootloader na janela do Android…")
                if (!awaitPermission(boot)) throw FlasherException("Permissão USB negada para o modo bootloader.")
            }

            val serial = CdcAcmSerial(usbManager, boot)
            if (!withContext(Dispatchers.IO) { serial.open(115200) }) {
                throw FlasherException("Não foi possível abrir a porta USB do bootloader. Desconecte e reconecte a placa e tente novamente.")
            }
            try {
                serial.setDirectMode(true)
                val flasher = EsptoolFlasher(serial) { message -> flashLog(message) }

                setFlashPhase(FlashPhase.SYNCING, "Sincronizando com o bootloader…")
                withContext(Dispatchers.IO) {
                    flasher.syncOrThrow()
                    flasher.verifyEsp32C3()
                }
                flashLog("Bootloader sincronizado.")

                setFlashPhase(FlashPhase.WRITING, "Apagando a flash e gravando o firmware…", indeterminate = false, progress = 0f)
                var lastPercent = -1
                withContext(Dispatchers.IO) {
                    flasher.flash(firmware) { progress ->
                        val clamped = progress.coerceIn(0f, 1f)
                        val percent = (clamped * 100).toInt().coerceIn(0, 100)
                        if (percent != lastPercent || clamped >= 1f) {
                            lastPercent = percent
                            _flash.update { state ->
                                if (state.active) {
                                    state.copy(
                                        phase = FlashPhase.WRITING,
                                        progress = clamped,
                                        indeterminate = false,
                                        message = "Gravando firmware… $percent%",
                                    )
                                } else {
                                    state
                                }
                            }
                        }
                    }
                }
                flashLog("Firmware gravado. Reiniciando a placa…")
            } finally {
                runCatching { serial.close() }
            }

            setFlashPhase(FlashPhase.REBOOTING, "Reiniciando e aguardando o MicroPython iniciar…")
            waitForDetach(boot.deviceId, 2000)
            val othersNow = currentCompatibleDevices()
                .filter { it.deviceId != boot.deviceId }
                .map { it.deviceId }
                .toSet()
            waitForReattach(othersNow, targetSerial, 15_000)

            // Aguarda o MicroPython responder e já deixa a placa conectada.
            var info: BoardInfo? = null
            var installedKey: String? = null
            var installedLabel: String? = null
            var lastProbeIssue: String? = null
            val probeDeadline = System.nanoTime() + 18_000L * 1_000_000L
            while (System.nanoTime() < probeDeadline) {
                val dev = currentCompatibleDevices().firstOrNull { it.deviceId !in othersNow }
                if (dev == null) {
                    delay(250)
                    continue
                }
                if (!usbManager.hasPermission(dev)) {
                    setFlashPhase(FlashPhase.WAITING_PERMISSION, "Autorize a placa novamente para conectar ao MicroPython…")
                    if (!awaitPermission(dev)) {
                        throw FlasherException("Permissão USB negada ao conectar após a gravação.")
                    }
                }
                val port = UsbPorts.toPortInfo(usbManager, dev)
                val link = CdcAcmSerial(usbManager, dev)
                if (!withContext(Dispatchers.IO) { link.open(115200) }) {
                    lastProbeIssue = "não foi possível abrir a porta CDC-ACM após o reboot"
                    delay(250)
                    continue
                }
                val session = SerialSession(port.key, link)
                val probeOutcome = withContext(Dispatchers.IO) {
                    runCatching { MicroPythonClient.probeWithError(session) }
                }
                val probed = probeOutcome.getOrNull()?.first
                if (probed != null) {
                    sessions[port.key] = session
                    autoReconnectKeys += port.key
                    terminalJobs.remove(port.key)?.cancel()
                    terminalJobs[port.key] = collectTerminal(port.key, session)
                    refreshPorts()
                    updateBoard(port.key) {
                        it.copy(
                            stage = BoardStage.CONNECTED,
                            info = probed,
                            hasPermission = true,
                            message = "MicroPython pronto",
                        )
                    }
                    selectBoardInternal(port.key)
                    info = probed
                    installedKey = port.key
                    installedLabel = port.label
                    Diagnostics.info(
                        "FLASH",
                        "MicroPython pós-gravação detectado em ${port.label}: ${probed.microPythonVersion} (${probed.board}).",
                        details = "key=${port.key} deviceId=${port.deviceId} id=${probed.uniqueId}",
                    )
                    break
                } else {
                    lastProbeIssue = probeOutcome.exceptionOrNull()?.let { "exceção no probe: ${it.message}" }
                        ?: probeOutcome.getOrNull()?.second?.let { describeExecFailure(it) }
                        ?: "sem resposta do Raw REPL"
                    runCatching { session.close() }
                    delay(300)
                }
            }

            val boardInfo = info ?: run {
                Diagnostics.warn("FLASH", "Probe pós-gravação sem sucesso após 18s.", details = "último motivo: ${lastProbeIssue ?: "tempo esgotado"}")
                throw FlasherException(
                    "O firmware foi gravado, mas o MicroPython não respondeu. " +
                        "Desconecte e reconecte o cabo USB e toque em Conectar na aba Placas."
                )
            }
            flashLog("MicroPython ${boardInfo.microPythonVersion} respondendo.")
            _flash.update {
                it.copy(
                    active = false,
                    phase = FlashPhase.DONE,
                    progress = 1f,
                    indeterminate = false,
                    message = "MicroPython ${boardInfo.microPythonVersion} instalado com sucesso!",
                    error = null,
                    boardInfo = boardInfo,
                    targetKey = installedKey,
                    targetLabel = installedLabel,
                )
            }
            addActivity("MicroPython ${boardInfo.microPythonVersion} gravado em ${installedLabel ?: initialPort.label}")
            Diagnostics.info(
                "FLASH",
                "Gravação concluída com sucesso: ${boardInfo.microPythonVersion} em ${installedLabel ?: initialPort.label}.",
                details = "firmware=${_flash.value.firmwareName} tamanho=${firmware.size} key=${installedKey ?: "-"}",
            )
            refreshPorts()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Falha inesperada durante a gravação."
            val line = "${stamp()}  ERRO: $msg"
            _flash.update { it.copy(log = (it.log + line).takeLast(80)) }
            finishFlashError(msg, e)
        }
    }

    fun dismissFlashResult() {
        if (_flash.value.active) return
        _flash.value = FlashState()
    }

    // ---------------------------------------------------------------- Arquivos da placa

    fun refreshBoardFiles(key: String) {
        val session = sessions[key] ?: return
        if (!session.isOpen()) return
        updateBoard(key) { it.copy(filesLoading = true, filesError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { MicroPythonClient.listFiles(session) }
            }
            result.onSuccess { files ->
                updateBoard(key) { it.copy(files = files, filesLoading = false, filesError = null) }
                Diagnostics.info("ARQUIVOS", "Lista de arquivos atualizada em ${boardLabel(key)}: ${files.size} item(ns).")
            }.onFailure { error ->
                Diagnostics.error(
                    "ARQUIVOS",
                    "Falha ao listar arquivos de ${boardLabel(key)}: ${error.message}",
                    error,
                    details = "key=$key sessãoAberta=${session.isOpen()}",
                )
                updateBoard(key) {
                    it.copy(filesLoading = false, filesError = error.message ?: "Falha ao listar arquivos.")
                }
            }
        }
    }

    suspend fun fetchBoardFile(key: String, name: String): Result<ByteArray> {
        val session = sessions[key] ?: run {
            Diagnostics.warn("ARQUIVOS", "Leitura de '$name' solicitada com a placa desconectada.", details = "key=$key")
            return Result.failure(IOException("Placa desconectada."))
        }
        return withContext(Dispatchers.IO) {
            runCatching { MicroPythonClient.readFile(session, name) }.onFailure { error ->
                Diagnostics.error(
                    "ARQUIVOS",
                    "Falha ao ler '$name' de ${boardLabel(key)}: ${error.message}",
                    error,
                    details = "key=$key sessãoAberta=${session.isOpen()}",
                )
            }
        }
    }

    suspend fun executeBoardFile(
        key: String,
        name: String,
        timeoutMs: Long = 30_000,
        shouldStop: () -> Boolean,
    ): Result<ExecResult> {
        val session = sessions[key] ?: run {
            Diagnostics.warn("ARQUIVOS", "Execução de '$name' solicitada com a placa desconectada.", details = "key=$key")
            return Result.failure(IOException("Placa desconectada."))
        }
        Diagnostics.info("ARQUIVOS", "Executando '$name' em ${boardLabel(key)}…", details = "key=$key timeoutMs=$timeoutMs")
        return withContext(Dispatchers.IO) {
            runCatching {
                val quoted = MicroPythonClient.pyString(name)
                val code = "exec(open($quoted, \"rb\").read())\n"
                MicroPythonClient.execRaw(session, code, timeoutMs = timeoutMs, shouldStop = shouldStop)
            }.onSuccess { result ->
                when {
                    result.error != null -> Diagnostics.error(
                        "ARQUIVOS",
                        "Execução de '$name' falhou em ${boardLabel(key)}: ${result.error}",
                        details = "tempo=${result.durationMs}ms\nstdout:\n${result.stdout.take(2500)}\nstderr:\n${result.stderr.take(2500)}",
                    )
                    result.interrupted -> Diagnostics.info("ARQUIVOS", "Execução de '$name' interrompida pelo usuário.")
                    result.timedOut -> Diagnostics.warn(
                        "ARQUIVOS",
                        "Execução de '$name' atingiu o tempo limite em ${boardLabel(key)}.",
                        details = "stdout parcial:\n${result.stdout.take(2500)}",
                    )
                    result.stderr.isNotBlank() -> Diagnostics.warn(
                        "ARQUIVOS",
                        "'$name' terminou com erros em ${boardLabel(key)}.",
                        details = "stdout:\n${result.stdout.take(2500)}\nstderr:\n${result.stderr.take(2500)}",
                    )
                    else -> Diagnostics.info("ARQUIVOS", "'$name' executado com sucesso em ${boardLabel(key)} (${result.durationMs}ms).")
                }
            }.onFailure { error ->
                Diagnostics.error(
                    "ARQUIVOS",
                    "Erro inesperado ao executar '$name' em ${boardLabel(key)}: ${error.message}",
                    error,
                    details = "key=$key",
                )
            }
        }
    }

    suspend fun deleteBoardFile(key: String, name: String): Result<Unit> {
        val session = sessions[key] ?: run {
            Diagnostics.warn("ARQUIVOS", "Exclusão de '$name' solicitada com a placa desconectada.", details = "key=$key")
            return Result.failure(IOException("Placa desconectada."))
        }
        val result = withContext(Dispatchers.IO) {
            runCatching { MicroPythonClient.deleteFile(session, name) }.onFailure { error ->
                Diagnostics.error(
                    "ARQUIVOS",
                    "Falha ao excluir '$name' de ${boardLabel(key)}: ${error.message}",
                    error,
                    details = "key=$key",
                )
            }.onSuccess {
                Diagnostics.info("ARQUIVOS", "Arquivo '$name' excluído de ${boardLabel(key)}.")
            }
        }
        if (result.isSuccess) refreshBoardFiles(key)
        return result
    }

    fun interruptBoard(key: String) {
        val session = sessions[key] ?: return
        viewModelScope.launch(Dispatchers.IO) { MicroPythonClient.interrupt(session) }
    }

    // ---------------------------------------------------------------- Projetos (CRUD)

    private fun loadProjects() {
        val loaded = store.load()
        if (loaded == null) {
            val seed = listOf(Templates.defaultProject())
            _projects.value = seed
            runCatching { store.save(seed) }
        } else {
            _projects.value = loaded
        }
    }

    private fun persistNow() {
        runCatching { store.save(_projects.value) }
    }

    private fun schedulePersist() {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            delay(450)
            withContext(Dispatchers.IO) { persistNow() }
        }
    }

    private fun updateProject(projectId: String, transform: (Project) -> Project) {
        _projects.update { list ->
            list.map { project ->
                if (project.id == projectId) transform(project).copy(updatedAt = System.currentTimeMillis()) else project
            }
        }
        schedulePersist()
    }

    fun createProject(name: String, description: String, templateId: String): String {
        val project = Templates.createProject(name, description, templateId)
        _projects.update { listOf(project) + it }
        schedulePersist()
        addActivity("Projeto '${project.name}' criado")
        Diagnostics.info("PROJETO", "Projeto '${project.name}' criado com o modelo '$templateId'.", details = "id=${project.id} arquivos=${project.files.joinToString { it.name }}")
        return project.id
    }

    fun duplicateProject(projectId: String) {
        val source = _projects.value.firstOrNull { it.id == projectId } ?: return
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} (cópia)",
            createdAt = now,
            updatedAt = now,
        )
        _projects.update { listOf(copy) + it }
        schedulePersist()
        toast("Projeto duplicado.")
    }

    fun deleteProject(projectId: String) {
        Diagnostics.info("PROJETO", "Projeto excluído pelo usuário.", details = "id=$projectId nome=${_projects.value.firstOrNull { it.id == projectId }?.name ?: "?"}")
        cancelFlags[projectId]?.set(true)
        runJobs.remove(projectId)?.cancel()
        runTargetKeys[projectId]?.forEach { key -> sessions[key]?.let { MicroPythonClient.interrupt(it) } }
        cancelFlags.remove(projectId)
        runTargetKeys.remove(projectId)
        _projectRuns.update { LinkedHashMap(it).apply { remove(projectId) } }
        _projects.update { list -> list.filterNot { it.id == projectId } }
        schedulePersist()
    }

    fun updateProjectMeta(projectId: String, name: String, description: String) {
        updateProject(projectId) {
            it.copy(name = name.trim().ifBlank { it.name }, description = description.trim())
        }
    }

    fun updateProjectFile(projectId: String, fileName: String, content: String) {
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return
        val current = project.files.firstOrNull { it.name == fileName } ?: return
        if (current.content == content) return
        updateProject(projectId) { p ->
            p.copy(files = p.files.map { if (it.name == fileName) it.copy(content = content) else it })
        }
    }

    /** Retorna uma mensagem de erro, ou null em caso de sucesso. */
    fun addProjectFile(projectId: String, rawName: String): String? {
        val name = rawName.trim()
        if (!MicroPythonClient.isValidFileName(name)) {
            return "Nome inválido. Use letras, números, ponto, hífen ou sublinhado (sem espaços ou barras)."
        }
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return "Projeto não encontrado."
        if (project.files.any { it.name == name }) return "Já existe um arquivo chamado $name."
        val initial = if (name == "boot.py") "# boot.py — executado no início de cada reinício.\n" else "# $name\n"
        updateProject(projectId) { it.copy(files = it.files + ProjectFile(name, initial)) }
        return null
    }

    fun deleteProjectFile(projectId: String, fileName: String) {
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return
        if (project.files.size <= 1) {
            toast("O projeto precisa ter pelo menos um arquivo.")
            return
        }
        updateProject(projectId) { p -> p.copy(files = p.files.filterNot { it.name == fileName }) }
    }

    fun toggleProjectDevice(projectId: String, deviceKey: String) {
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return
        if (project.devices.any { it.deviceKey == deviceKey }) {
            updateProject(projectId) { p -> p.copy(devices = p.devices.filterNot { it.deviceKey == deviceKey }) }
        } else {
            val board = _boards.value[deviceKey]
            val alias = "placa-${project.devices.size + 1}"
            val role = if (project.devices.isEmpty()) "principal" else "secundário"
            updateProject(projectId) { p ->
                p.copy(devices = p.devices + ProjectDevice(deviceKey, alias, role))
            }
            addActivity("Placa '${board?.title ?: deviceKey}' adicionada ao projeto '${project.name}'")
        }
    }

    fun updateProjectDevice(projectId: String, deviceKey: String, alias: String, role: String) {
        updateProject(projectId) { p ->
            p.copy(devices = p.devices.map {
                if (it.deviceKey == deviceKey) it.copy(alias = alias, role = role) else it
            })
        }
    }

    // ---------------------------------------------------------------- Projetos (execução)

    private fun deviceConfigPython(project: Project, device: ProjectDevice): String = buildString {
        appendLine("# Gerado automaticamente pelo MicroLab ESP ao enviar o projeto.")
        appendLine("# Não edite este arquivo na placa: ele é recriado a cada envio.")
        appendLine("PROJECT = ${MicroPythonClient.pyString(project.name)}")
        appendLine("ALIAS = ${MicroPythonClient.pyString(device.alias)}")
        appendLine("ROLE = ${MicroPythonClient.pyString(device.role)}")
    }

    private fun buildProjectFiles(project: Project, deviceKey: String): List<ProjectFile> {
        val device = project.device(deviceKey)
        val base = project.files.filter { it.name != "device_config.py" }.toMutableList()
        if (device != null) {
            base += ProjectFile("device_config.py", deviceConfigPython(project, device))
        }
        return base
    }

    private suspend fun deployFiles(session: SerialSession, files: List<ProjectFile>) {
        for (file in files) {
            MicroPythonClient.writeFile(session, file.name, file.content.toByteArray(Charsets.UTF_8))
        }
    }

    private fun updateRun(projectId: String, transform: (ProjectRunState) -> ProjectRunState) {
        _projectRuns.update { current ->
            LinkedHashMap(current).apply {
                put(projectId, transform(this[projectId] ?: ProjectRunState()))
            }
        }
    }

    private fun updateOutput(projectId: String, deviceKey: String, transform: (BoardOutput) -> BoardOutput) {
        updateRun(projectId) { run ->
            val existing = run.outputs[deviceKey] ?: return@updateRun run
            run.copy(outputs = LinkedHashMap(run.outputs).apply { put(deviceKey, transform(existing)) })
        }
    }

    private fun addRunLog(projectId: String, message: String) {
        val line = "${stamp()}  $message"
        updateRun(projectId) { it.copy(logs = (it.logs + line).takeLast(120)) }
    }

    /**
     * Prepara o estado de execução e dispara [block] com as placas conectadas
     * associadas ao projeto. Devolve false quando não há alvo ou já existe job.
     */
    private fun launchProjectJob(
        projectId: String,
        mode: String,
        block: suspend (Project, List<Pair<ProjectDevice, BoardUi>>) -> Unit,
    ): Boolean {
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return false
        if (runJobs[projectId]?.isActive == true) {
            toast("Já existe uma operação em andamento neste projeto.")
            return false
        }
        val targets = project.devices.mapNotNull { pd ->
            _boards.value[pd.deviceKey]?.takeIf { it.isConnected }?.let { pd to it }
        }
        if (targets.isEmpty()) {
            Diagnostics.warn(
                "PROJETO",
                "Operação '$mode' ignorada: nenhuma placa conectada no projeto '${project.name}'.",
                details = "placas associadas=${project.devices.joinToString { "${it.alias}(${it.deviceKey})" }.ifBlank { "(nenhuma)" }}",
            )
            toast("Nenhuma placa do projeto está conectada. Adicione e conecte uma placa na aba Placas.")
            return false
        }
        Diagnostics.info(
            "PROJETO",
            "Operação '$mode' iniciada no projeto '${project.name}'.",
            details = "alvos:\n" + targets.joinToString("\n") { (pd, board) ->
                "  - ${pd.alias} (${pd.role}) key=${pd.deviceKey} board=${board.title} microPython=${board.info?.microPythonVersion ?: "-"}"
            } + "\narquivos do projeto: ${project.files.joinToString { it.name }}",
        )
        val flag = AtomicBoolean(false)
        cancelFlags[projectId] = flag
        runTargetKeys[projectId] = targets.map { it.first.deviceKey }

        val offline = project.devices.filter { pd -> targets.none { it.first.deviceKey == pd.deviceKey } }
        val intro = when (mode) {
            "run" -> "Executando main.py em ${targets.size} placa(s)…"
            "reboot" -> "Enviando projeto e reiniciando ${targets.size} placa(s)…"
            else -> "Enviando arquivos para ${targets.size} placa(s)…"
        }
        val logs = mutableListOf("${stamp()}  $intro")
        offline.forEach { pd -> logs += "${stamp()}  • ${pd.alias}: desconectada — ignorada" }
        updateRun(projectId) {
            ProjectRunState(
                running = true,
                mode = mode,
                logs = logs,
                outputs = targets.associate { (pd, board) ->
                    pd.deviceKey to BoardOutput(label = pd.alias.ifBlank { board.title }, status = "Na fila…")
                },
            )
        }

        runJobs[projectId] = viewModelScope.launch {
            try {
                block(project, targets)
                updateRun(projectId) { it.copy(running = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addRunLog(projectId, "Erro: ${e.message ?: "falha inesperada"}")
                Diagnostics.error(
                    "PROJETO",
                    "Erro inesperado na operação '$mode' do projeto '${project.name}': ${e.message}",
                    e,
                    details = "alvos=${targets.joinToString { it.first.deviceKey }}",
                )
            } finally {
                updateRun(projectId) { run ->
                    run.copy(
                        running = false,
                        outputs = run.outputs.mapValues { (_, out) ->
                            if (out.running) out.copy(running = false, status = "Finalizado") else out
                        },
                    )
                }
                runJobs.remove(projectId)
                cancelFlags.remove(projectId)
                runTargetKeys.remove(projectId)
            }
        }
        return true
    }

    fun deployProject(projectId: String, reboot: Boolean) {
        launchProjectJob(projectId, if (reboot) "reboot" else "deploy") { project, targets ->
            coroutineScope {
                targets.map { (pd, board) ->
                    async {
                        val label = pd.alias.ifBlank { board.title }
                        val session = sessions[pd.deviceKey]
                        if (session == null || !session.isOpen()) {
                            Diagnostics.warn("PROJETO", "Deploy ignorou '$label': sessão USB fechada.", details = "projeto=${project.name} key=${pd.deviceKey}")
                            updateOutput(projectId, pd.deviceKey) {
                                it.copy(status = "Desconectada", running = false, ok = false, stderr = "Porta USB fechada.")
                            }
                            addRunLog(projectId, "✗ $label: placa desconectada")
                            return@async
                        }
                        updateOutput(projectId, pd.deviceKey) {
                            it.copy(status = "Enviando…", running = true, stdout = "", stderr = "", ok = null)
                        }
                        try {
                            val files = buildProjectFiles(project, pd.deviceKey)
                            withContext(Dispatchers.IO) { deployFiles(session, files) }
                            addRunLog(projectId, "✓ $label: ${files.size} arquivo(s) enviado(s)")
                            Diagnostics.info(
                                "PROJETO",
                                "Deploy para '$label' concluído (${files.size} arquivos).",
                                details = "projeto=${project.name} key=${pd.deviceKey} reboot=$reboot arquivos=${files.joinToString { "${it.name}(${it.content.length}B)" }}",
                            )
                            if (reboot) {
                                updateOutput(projectId, pd.deviceKey) { it.copy(status = "Reiniciando…") }
                                withContext(Dispatchers.IO) { MicroPythonClient.softReboot(session) }
                                updateOutput(projectId, pd.deviceKey) {
                                    it.copy(status = "main.py em execução (boot)", running = false, ok = true)
                                }
                                addRunLog(projectId, "↻ $label: reiniciada; main.py rodando no boot")
                                Diagnostics.info("PROJETO", "Placa '$label' reiniciada para executar main.py no boot.")
                            } else {
                                updateOutput(projectId, pd.deviceKey) {
                                    it.copy(status = "Enviado", running = false, ok = true)
                                }
                            }
                        } catch (e: Exception) {
                            Diagnostics.error(
                                "PROJETO",
                                "Falha no deploy para '$label' no projeto '${project.name}': ${e.message}",
                                e,
                                details = "key=${pd.deviceKey} reboot=$reboot arquivos=${project.files.joinToString { it.name }} placa=${board.title}",
                            )
                            updateOutput(projectId, pd.deviceKey) {
                                it.copy(
                                    status = "Erro",
                                    running = false,
                                    ok = false,
                                    stderr = e.message ?: "Falha ao enviar arquivos.",
                                )
                            }
                            addRunLog(projectId, "✗ $label: ${e.message ?: "falha ao enviar"}")
                        }
                    }
                }.awaitAll()
            }
        }
    }

    fun runProjectMain(projectId: String) {
        val check = _projects.value.firstOrNull { it.id == projectId } ?: return
        if (check.files.none { it.name == "main.py" }) {
            toast("Adicione um main.py ao projeto para executar.")
            return
        }
        launchProjectJob(projectId, "run") { project, targets ->
            coroutineScope {
                targets.map { (pd, board) ->
                    async {
                        val label = pd.alias.ifBlank { board.title }
                        val session = sessions[pd.deviceKey]
                        if (session == null || !session.isOpen()) {
                            updateOutput(projectId, pd.deviceKey) {
                                it.copy(status = "Desconectada", running = false, ok = false, stderr = "Porta USB fechada.")
                            }
                            addRunLog(projectId, "✗ $label: placa desconectada")
                            return@async
                        }
                        updateOutput(projectId, pd.deviceKey) {
                            it.copy(status = "Enviando…", running = true, stdout = "", stderr = "", ok = null)
                        }
                        try {
                            val files = buildProjectFiles(project, pd.deviceKey)
                            withContext(Dispatchers.IO) { deployFiles(session, files) }
                            updateOutput(projectId, pd.deviceKey) { it.copy(status = "Executando…") }
                            addRunLog(projectId, "▶ $label: executando main.py…")
                            val result = withContext(Dispatchers.IO) {
                                MicroPythonClient.execRaw(
                                    session = session,
                                    code = "exec(open(\"main.py\").read())\n",
                                    timeoutMs = 60_000,
                                    shouldStop = { cancelFlags[projectId]?.get() == true },
                                    leaveFriendly = true,
                                )
                            }
                            val status = when {
                                result.interrupted -> "Interrompido"
                                result.timedOut -> "Tempo esgotado (60s)"
                                result.error != null -> "Erro"
                                result.stderr.isNotBlank() -> "Concluído com erros"
                                else -> "Concluído"
                            }
                            val ok = result.error == null && !result.timedOut && !result.interrupted && result.stderr.isBlank()
                            updateOutput(projectId, pd.deviceKey) {
                                it.copy(
                                    status = status,
                                    stdout = result.stdout,
                                    stderr = result.stderr.ifBlank { result.error.orEmpty() },
                                    running = false,
                                    ok = ok,
                                )
                            }
                            when {
                                result.error != null -> addRunLog(projectId, "✗ $label: ${result.error}")
                                result.interrupted -> addRunLog(projectId, "■ $label: interrompido")
                                else -> addRunLog(projectId, "✓ $label: $status")
                            }
                            val outputDetails = buildString {
                                appendLine("projeto=${project.name} placa=$label key=${pd.deviceKey} modo=run duração=${result.durationMs}ms status=$status")
                                appendLine("--- stdout (${result.stdout.length} chars) ---")
                                appendLine(result.stdout.take(3000))
                                appendLine("--- stderr (${result.stderr.length} chars) ---")
                                appendLine(result.stderr.take(3000))
                                if (result.error != null) appendLine("--- erro ---\n${result.error}")
                            }
                            when {
                                result.error != null -> Diagnostics.error(
                                    "REPL",
                                    "Execução de main.py falhou em '$label': ${result.error}",
                                    details = outputDetails,
                                )
                                result.timedOut -> Diagnostics.warn(
                                    "REPL",
                                    "Execução de main.py atingiu 60s em '$label' e foi interrompida.",
                                    details = outputDetails,
                                )
                                result.stderr.isNotBlank() -> Diagnostics.warn(
                                    "REPL",
                                    "main.py terminou com erros em '$label'.",
                                    details = outputDetails,
                                )
                                result.interrupted -> Diagnostics.info("REPL", "Execução de main.py interrompida pelo usuário em '$label'.")
                                else -> Diagnostics.info("REPL", "main.py executado com sucesso em '$label' (${result.durationMs}ms).")
                            }
                        } catch (e: Exception) {
                            Diagnostics.error(
                                "REPL",
                                "Erro inesperado ao executar main.py em '$label' no projeto '${project.name}': ${e.message}",
                                e,
                                details = "key=${pd.deviceKey} placa=${board.title} microPython=${board.info?.microPythonVersion ?: "-"}",
                            )
                            updateOutput(projectId, pd.deviceKey) {
                                it.copy(
                                    status = "Erro",
                                    running = false,
                                    ok = false,
                                    stderr = e.message ?: "Falha ao executar.",
                                )
                            }
                            addRunLog(projectId, "✗ $label: ${e.message ?: "falha ao executar"}")
                        }
                    }
                }.awaitAll()
            }
        }
    }

    fun stopProjectRun(projectId: String) {
        val flag = cancelFlags[projectId] ?: return
        if (!flag.compareAndSet(false, true)) return
        Diagnostics.info("PROJETO", "Interrupção solicitada pelo usuário.", details = "projectId=$projectId alvos=${runTargetKeys[projectId].orEmpty()}")
        addRunLog(projectId, "Interrompendo execução…")
        val sessionsToInterrupt = runTargetKeys[projectId].orEmpty().mapNotNull { sessions[it] }
        viewModelScope.launch(Dispatchers.IO) {
            sessionsToInterrupt.forEach { MicroPythonClient.interrupt(it) }
        }
    }

    // ---------------------------------------------------------------- Diagnóstico

    /** Monta o relatório completo (ambiente + estado atual + logs + stack traces). */
    fun buildDiagnosticReport(filter: DiagnosticFilter): String {
        val total = Diagnostics.snapshot().size
        val entries = Diagnostics.entriesFor(filter)
        return Diagnostics.buildReport(
            context = app,
            filteredEntries = entries,
            totalEntries = total,
            stateSummary = diagnosticStateSummary(),
            filter = filter,
        )
    }

    private fun diagnosticStateSummary(): String = buildString {
        val flashState = _flash.value
        appendLine("Firmware embutido: ${officialFirmware.version} — ${officialFirmware.fileName} (${officialFirmware.sizeBytes} bytes)")
        appendLine("SHA-256 do firmware: ${officialFirmware.sha256}")
        appendLine(
            "Gravação: ativa=${flashState.active} fase=${flashState.phase} progresso=${(flashState.progress * 100).toInt()}% " +
                "alvo=${flashState.targetLabel ?: "-"} key=${flashState.targetKey ?: "-"} firmware=${flashState.firmwareName.ifBlank { "-" }} erro=${flashState.error ?: "-"}"
        )
        appendLine("Portas USB compatíveis: ${_ports.value.size}")
        _ports.value.forEach { p ->
            appendLine("  - ${p.label} ${UsbPorts.hexId(p.vendorId, p.productId)} deviceId=${p.deviceId} key=${p.key} serial=${p.serial ?: "-"} permissão=${p.hasPermission}")
        }
        appendLine("Placas: ${_boards.value.size}")
        _boards.value.values.forEach { b ->
            appendLine("  - ${b.title} key=${b.key} estágio=${b.stage} microPython=${b.info?.microPythonVersion ?: "-"} board=${b.info?.board ?: "-"} mensagem=${b.message ?: "-"}")
        }
        appendLine("Sessões abertas: ${sessions.keys.sorted().joinToString().ifBlank { "(nenhuma)" }}")
        appendLine("Reconexão automática: ${autoReconnectKeys.sorted().joinToString().ifBlank { "(nenhuma)" }}")
        val activeRuns = runJobs.filterValues { it.isActive }.keys
        appendLine("Jobs de projeto ativos: ${activeRuns.joinToString().ifBlank { "(nenhum)" }}")
        appendLine("Projetos salvos: ${_projects.value.size}")
        val selected = _selectedBoardKey.value
        appendLine("Console selecionado: ${selected?.let { k -> _boards.value[k]?.title ?: k } ?: "(nenhum)"}")
    }

    fun clearDiagnostics() {
        Diagnostics.clear()
    }

    // ---------------------------------------------------------------- Utilidades

    private fun deviceLabel(device: UsbDevice): String = runCatching { UsbPorts.labelFor(device) }.getOrDefault("Dispositivo USB")

    private fun deviceDescription(device: UsbDevice): String = buildString {
        append("deviceId=${device.deviceId} ")
        append("vid:pid=${UsbPorts.hexId(device.vendorId, device.productId)} ")
        append("serial=${UsbPorts.serialOf(device) ?: "-"} ")
        append("interfaces=${device.interfaceCount}")
        runCatching {
            for (i in 0 until device.interfaceCount) {
                val intf = device.getInterface(i)
                append("\n  intf[$i] id=${intf.id} class=${intf.interfaceClass} subclass=${intf.interfaceSubclass} endpoints=${intf.endpointCount}")
            }
        }
    }

    private fun boardLabel(key: String): String = _boards.value[key]?.title ?: key

    private fun describeExecFailure(result: ExecResult): String = when {
        result.error != null -> "erro: ${result.error}"
        result.timedOut -> "tempo esgotado (${result.durationMs}ms)"
        result.interrupted -> "interrompido"
        result.stderr.isNotBlank() -> "stderr: ${result.stderr.take(1000)}"
        else -> "Raw REPL não retornou informações da placa"
    }

    private fun stamp(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    fun addActivity(message: String, isError: Boolean = false) {
        val item = ActivityItem(id = activityIds.incrementAndGet(), message = message, isError = isError)
        _activities.update { (listOf(item) + it).take(30) }
    }

    fun toast(message: String) {
        _messages.tryEmit(message)
    }

    @Suppress("DEPRECATION")
    private fun Intent.usbDeviceExtra(): UsbDevice? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        const val ACTION_USB_PERMISSION = "app.microlab.esp.USB_PERMISSION"
        private const val MAX_TERMINAL_CHARS = 120_000
    }
}
