package app.microlab.esp.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.usb.PortInfo
import app.microlab.esp.usb.UsbPorts
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirmwareScreen(
    ports: List<PortInfo>,
    flash: FlashState,
    official: FirmwareInfo,
    initialTargetKey: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onStartOfficial: (PortInfo, Boolean) -> Unit,
    onStartCustom: (PortInfo, ByteArray, String, Boolean) -> Unit,
    onDismissResult: () -> Unit,
    onOpenConsole: (String?) -> Unit,
    onOpenGuide: (Int) -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedKey by rememberSaveable { mutableStateOf(initialTargetKey) }
    var customName by remember { mutableStateOf<String?>(null) }
    var customBytes by remember { mutableStateOf<ByteArray?>(null) }
    var customError by remember { mutableStateOf<String?>(null) }
    var customLoading by remember { mutableStateOf(false) }
    var confirmFlash by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            customLoading = true
            customError = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IOException("Não foi possível abrir o arquivo selecionado.")
                        if (bytes.isEmpty()) throw IOException("O arquivo está vazio.")
                        if (bytes.size > 16 * 1024 * 1024) throw IOException("Arquivo muito grande (máximo de 16 MB).")
                        if ((bytes[0].toInt() and 0xFF) != 0xE9) {
                            throw IOException("O arquivo não parece ser uma imagem de firmware ESP (o primeiro byte deveria ser 0xE9).")
                        }
                        name to bytes
                    }
                }
                customLoading = false
                result.onSuccess { (name, bytes) ->
                    customName = name
                    customBytes = bytes
                }.onFailure { error ->
                    customError = error.message ?: "Falha ao ler o arquivo."
                }
            }
        }
    }

    LaunchedEffect(ports) {
        if (selectedKey == null || ports.none { it.key == selectedKey }) {
            selectedKey = ports.firstOrNull()?.key
        }
    }

    val selectedPort = ports.firstOrNull { it.key == selectedKey } ?: ports.firstOrNull()

    fun launchFlash(skipReset: Boolean) {
        val port = selectedPort ?: return
        val bytes = customBytes
        if (bytes != null) {
            onStartCustom(port, bytes, customName ?: "firmware.bin", skipReset)
        } else {
            onStartOfficial(port, skipReset)
        }
    }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Bg,
                    titleContentColor = TextPrimary,
                    navigationIconContentColor = TextPrimary,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                    }
                },
                title = {
                    Column {
                        Text("Gravar MicroPython", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Firmware oficial incluído no app",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when {
                flash.phase == FlashPhase.DONE && !flash.active -> {
                    DoneSection(
                        flash = flash,
                        onOpenConsole = { onOpenConsole(flash.targetKey) },
                        onFinish = onDismissResult,
                    )
                }

                flash.active || flash.phase == FlashPhase.FAILED -> {
                    FlashProgressSection(
                        flash = flash,
                        canRetry = selectedPort != null,
                        onRetryAuto = { launchFlash(false) },
                        onRetryManual = { launchFlash(true) },
                        onCancel = onDismissResult,
                        onWatchBootloaderGuide = { onOpenGuide(4) },
                        onCopyDiagnostics = onCopyDiagnostics,
                        onOpenLogs = onOpenLogs,
                    )
                }

                else -> {
                    // Formulário de configuração
                    AppCard(contentPadding = PaddingValues(16.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            IconBadge(iconRes = R.drawable.ic_flash, tint = Amber, background = AmberDeep, size = 46.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (customBytes != null) "FIRMWARE PERSONALIZADO" else "FIRMWARE OFICIAL INCLUÍDO",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (customBytes != null) Sky else Mint,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (customBytes != null) customName ?: "firmware.bin" else official.version,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    if (customBytes != null) {
                                        "${formatBytes(customBytes?.size?.toLong() ?: 0L)}  •  imagem completa (offset 0x0)"
                                    } else {
                                        "${official.board}  •  ${official.date}  •  ${formatBytes(official.sizeBytes)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                if (customBytes == null) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        "SHA-256 ${official.sha256.take(20)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { picker.launch(arrayOf("*/*")) },
                                enabled = !customLoading,
                                shape = RoundedCornerShape(11.dp),
                                border = BorderStroke(1.dp, Stroke),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                if (customLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Mint, strokeWidth = 2.dp)
                                } else {
                                    Icon(painterResource(R.drawable.ic_folder), null, tint = Sky, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(if (customLoading) "Lendo…" else "Escolher .bin", color = TextPrimary)
                            }
                            if (customBytes != null) {
                                TextButton(onClick = {
                                    customBytes = null
                                    customName = null
                                    customError = null
                                }) {
                                    Text("Usar o oficial", color = Mint)
                                }
                            }
                        }
                        if (customError != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(customError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Red)
                        }
                        if (customBytes != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Use apenas imagens completas para ESP32-C3 gravadas no offset 0x0 (como o firmware oficial do MicroPython). Imagens somente do app não funcionam.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFD98A),
                            )
                        }
                    }

                    Surface(
                        onClick = { onOpenGuide(0) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = Surface1,
                        border = BorderStroke(1.dp, Stroke),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(MintDeep),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = Mint, modifier = Modifier.size(19.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Como conectar e permitir o USB", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    "Veja a animação passo a passo antes de gravar",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Icon(Icons.Default.ArrowForward, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }

                    SectionHeader(
                        title = "Placa de destino",
                        subtitle = if (ports.isEmpty()) "Nenhuma placa compatível detectada"
                        else "${ports.size} placa${if (ports.size == 1) "" else "s"} compatível${if (ports.size == 1) "" else "is"} — selecione uma",
                    )

                    if (ports.isEmpty()) {
                        AppCard(contentPadding = PaddingValues(16.dp)) {
                            Text(
                                "Conecte a ESP32-C3 Super Mini com cabo USB-C de dados + adaptador OTG. Se a placa já estiver em modo bootloader, ela também aparece aqui.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = onRefresh,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                            ) {
                                Icon(painterResource(R.drawable.ic_usb), null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(7.dp))
                                Text("Procurar placas")
                            }
                        }
                    } else {
                        ports.forEach { port ->
                            val selected = port.key == selectedPort?.key
                            Surface(
                                onClick = { selectedKey = port.key },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MintDeep.copy(alpha = 0.65f) else Surface1,
                                border = BorderStroke(1.dp, if (selected) Mint.copy(alpha = 0.55f) else Stroke),
                            ) {
                                Row(
                                    modifier = Modifier.padding(13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier.size(20.dp).clip(CircleShape)
                                            .border(2.dp, if (selected) Mint else Stroke, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Box(Modifier.size(10.dp).clip(CircleShape).background(Mint))
                                        }
                                    }
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(port.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                        Text(
                                            "${UsbPorts.hexId(port.vendorId, port.productId)}  •  ${port.serial ?: "sem serial"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Pill(
                                        text = if (port.hasPermission) "autorizada" else "pedir permissão",
                                        fg = if (port.hasPermission) Mint else Amber,
                                        bg = if (port.hasPermission) MintDeep else AmberDeep,
                                    )
                                }
                            }
                        }
                    }

                    InfoNote(
                        title = "O que acontece ao gravar",
                        text = "A gravação substitui o firmware e apaga os arquivos atuais da placa. O app reinicia a ESP32-C3 em modo bootloader, grava a imagem completa no offset 0x0, reinicia e testa o MicroPython. Não desconecte o cabo durante o processo.",
                        accent = Amber,
                    )

                    Button(
                        onClick = { confirmFlash = true },
                        enabled = selectedPort != null && !customLoading,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Mint,
                            contentColor = Color(0xFF04241A),
                            disabledContainerColor = Surface3,
                            disabledContentColor = TextMuted,
                        ),
                    ) {
                        Icon(painterResource(R.drawable.ic_flash), null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Gravar MicroPython", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }

                    Text(
                        "USB Serial/JTAG nativa  •  sem drivers  •  funciona offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (confirmFlash) {
        ConfirmDialog(
            title = "Gravar firmware?",
            text = "Isso substitui o firmware e apaga os arquivos atuais da placa ${selectedPort?.label ?: ""}. " +
                "Mantenha o cabo conectado durante todo o processo. Deseja continuar?",
            confirmLabel = "Gravar",
            destructive = true,
            onDismiss = { confirmFlash = false },
            onConfirm = {
                confirmFlash = false
                launchFlash(false)
            },
        )
    }
}

@Composable
private fun FlashProgressSection(
    flash: FlashState,
    canRetry: Boolean,
    onRetryAuto: () -> Unit,
    onRetryManual: () -> Unit,
    onCancel: () -> Unit,
    onWatchBootloaderGuide: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val failed = flash.phase == FlashPhase.FAILED
    val title = when (flash.phase) {
        FlashPhase.PREPARING -> "Preparando gravação"
        FlashPhase.WAITING_PERMISSION -> "Aguardando permissão USB"
        FlashPhase.WAITING_BOOTLOADER -> "Aguardando bootloader"
        FlashPhase.SYNCING -> "Sincronizando com a placa"
        FlashPhase.WRITING -> "Gravando firmware"
        FlashPhase.REBOOTING -> "Reiniciando a placa"
        FlashPhase.VERIFYING -> "Testando o MicroPython"
        FlashPhase.FAILED -> "Gravação não concluída"
        else -> "Gravando"
    }
    val logScroll = rememberScrollState()
    LaunchedEffect(flash.log.size) {
        if (flash.log.isNotEmpty()) runCatching { logScroll.animateScrollTo(logScroll.maxValue) }
    }

    AppCard(
        borderColor = if (failed) Red.copy(alpha = 0.45f) else Mint.copy(alpha = 0.3f),
        contentPadding = PaddingValues(17.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (failed) {
                IconBadge(iconRes = R.drawable.ic_stop, tint = Red, background = RedDeep, size = 42.dp, iconSize = 19.dp)
            } else {
                Box(
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(MintDeep),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Mint, strokeWidth = 2.5.dp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title + if (flash.phase == FlashPhase.WRITING) "  ${(flash.progress * 100).toInt()}%" else "",
                    style = MaterialTheme.typography.titleLarge,
                    color = if (failed) Red else TextPrimary,
                )
                Text(
                    flash.message.ifBlank { if (failed) "Algo deu errado." else "Aguarde…" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        FlashSteps(flash.phase)
        Spacer(Modifier.height(16.dp))

        if (failed) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = RedDeep.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Red.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = Red, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(9.dp))
                    Text(
                        flash.error ?: "Erro desconhecido durante a gravação.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFC2C2),
                    )
                }
            }
        } else if (flash.phase == FlashPhase.WRITING) {
            LinearProgressIndicator(
                progress = { flash.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                color = Mint,
                trackColor = Surface3,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                color = Mint,
                trackColor = Surface3,
            )
        }

        if (flash.log.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                shape = RoundedCornerShape(12.dp),
                color = TerminalBg,
                border = BorderStroke(1.dp, Stroke),
            ) {
                Text(
                    flash.log.joinToString("\n"),
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = TextSecondary,
                    ),
                    modifier = Modifier.verticalScroll(logScroll).padding(11.dp),
                )
            }
        }

        if (!failed) {
            Spacer(Modifier.height(14.dp))
            Text(
                "Mantenha o cabo conectado. Se o Android pedir permissão USB durante o processo, toque em Permitir.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
    }

    if (failed) {
        InfoNote(
            title = "Não entrou em modo bootloader?",
            text = "1. Segure o botão BOOT (GPIO 9) da placa.\n2. Toque rapidamente em RESET e solte.\n3. Solte o botão BOOT.\n4. A placa vai reaparecer na lista de destino. Toque em “Já está em modo bootloader — gravar agora”.",
            accent = Amber,
        )

        OutlinedButton(
            onClick = onCopyDiagnostics,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Mint.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = MintDeep.copy(alpha = 0.45f)),
        ) {
            Icon(painterResource(R.drawable.ic_copy), null, tint = Mint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
            Text("Copiar diagnóstico do erro", color = TextPrimary, fontWeight = FontWeight.SemiBold)
        }
        TextButton(onClick = onOpenLogs, modifier = Modifier.fillMaxWidth()) {
            Icon(painterResource(R.drawable.ic_terminal), null, tint = Sky, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text("Abrir todos os logs", color = Sky)
        }

        OutlinedButton(
            onClick = onWatchBootloaderGuide,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Amber.copy(alpha = 0.4f)),
        ) {
            Icon(Icons.Default.PlayArrow, null, tint = Amber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Ver animação do modo bootloader", color = Amber)
        }

        Button(
            onClick = onRetryAuto,
            enabled = canRetry,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Mint,
                contentColor = Color(0xFF04241A),
                disabledContainerColor = Surface3,
                disabledContentColor = TextMuted,
            ),
        ) {
            Icon(painterResource(R.drawable.ic_flash), null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("Tentar novamente (automático)")
        }
        OutlinedButton(
            onClick = onRetryManual,
            enabled = canRetry,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Amber.copy(alpha = 0.5f)),
        ) {
            Text(
                "Já está em modo bootloader — gravar agora",
                color = if (canRetry) Amber else TextMuted,
                textAlign = TextAlign.Center,
            )
        }
        if (!canRetry) {
            Text(
                "Conecte a placa novamente para continuar.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
            Text("Cancelar", color = TextSecondary)
        }
    }
}

@Composable
private fun FlashSteps(phase: FlashPhase) {
    val steps = listOf("Reset", "Boot", "Flash", "Reinicia", "Teste")
    val current = when (phase) {
        FlashPhase.PREPARING, FlashPhase.WAITING_PERMISSION -> 0
        FlashPhase.WAITING_BOOTLOADER -> 1
        FlashPhase.SYNCING, FlashPhase.WRITING -> 2
        FlashPhase.REBOOTING -> 3
        FlashPhase.VERIFYING -> 4
        FlashPhase.DONE -> 5
        FlashPhase.FAILED -> -1
        FlashPhase.IDLE -> 0
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        steps.forEachIndexed { index, label ->
            val done = phase == FlashPhase.DONE || (current in 0..4 && index < current)
            val active = current in 0..4 && index == current
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
                        .background(
                            when {
                                done -> Mint
                                active -> Amber
                                else -> Surface3
                            }
                        )
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        done -> Mint
                        active -> Amber
                        else -> TextMuted
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoneSection(
    flash: FlashState,
    onOpenConsole: () -> Unit,
    onFinish: () -> Unit,
) {
    AppCard(
        color = Color(0xFF0C2A20),
        borderColor = Mint.copy(alpha = 0.5f),
        contentPadding = PaddingValues(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(iconRes = R.drawable.ic_code, tint = Mint, background = MintDeep, size = 50.dp, iconSize = 25.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text("MicroPython instalado!", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    flash.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        FlashSteps(FlashPhase.DONE)
        val info = flash.boardInfo
        if (info != null) {
            Spacer(Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Pill(info.microPythonVersion, fg = Mint, bg = MintDeep)
                Pill(info.board, fg = Sky, bg = SkyDeep)
                info.freqHz?.let { Pill("${it / 1_000_000} MHz", fg = Violet, bg = VioletDeep) }
                info.freeMem?.let { Pill("RAM ${it / 1024} KB livre${if (it / 1024 == 1L) "" else "s"}", fg = Sky, bg = SkyDeep) }
                Pill("MAC ${info.macLabel}", fg = TextSecondary, bg = Surface2)
            }
        }
        Spacer(Modifier.height(16.dp))
        InfoNote(
            title = "Placa conectada e pronta",
            text = "O app já testou o REPL e deixou a placa conectada. Abra o console para rodar comandos ou vá em Projetos para enviar seu primeiro código.",
            accent = Mint,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onOpenConsole,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
        ) {
            Icon(painterResource(R.drawable.ic_terminal), null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("Abrir console", fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onFinish,
            modifier = Modifier.fillMaxWidth().height(46.dp),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Stroke),
        ) {
            Text("Concluir", color = TextPrimary)
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    val fromProvider = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
    return fromProvider?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "firmware.bin"
}
