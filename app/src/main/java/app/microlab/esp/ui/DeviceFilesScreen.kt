package app.microlab.esp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.esp.ExecResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceFilesScreen(
    board: BoardUi?,
    onBack: () -> Unit,
    onRefresh: (String) -> Unit,
    onFetchFile: suspend (String, String) -> Result<ByteArray>,
    onExecuteFile: suspend (String, String, Long, () -> Boolean) -> Result<ExecResult>,
    onDeleteFile: suspend (String, String) -> Result<Unit>,
    onInterrupt: (String) -> Unit,
    onOpenConsole: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var previewName by remember { mutableStateOf<String?>(null) }
    var previewContent by remember { mutableStateOf("") }
    var previewLoading by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }

    var execName by remember { mutableStateOf<String?>(null) }
    var execRunning by remember { mutableStateOf(false) }
    var execResult by remember { mutableStateOf<ExecResult?>(null) }
    var execError by remember { mutableStateOf<String?>(null) }
    val stopFlag = remember { AtomicBoolean(false) }

    val boardKey = board?.key
    LaunchedEffect(boardKey) {
        if (boardKey != null && board?.isConnected == true) onRefresh(boardKey)
    }

    DisposableEffect(boardKey) {
        onDispose {
            stopFlag.set(true)
        }
    }

    fun openPreview(name: String) {
        previewName = name
        previewLoading = true
        previewContent = ""
        previewError = null
        val key = boardKey ?: return
        scope.launch {
            val result = onFetchFile(key, name)
            if (previewName != name) return@launch
            previewLoading = false
            result.onSuccess { bytes ->
                previewContent = if (bytes.any { it == 0.toByte() }) {
                    val encoded = android.util.Base64.encodeToString(bytes.copyOf(minOf(bytes.size, 3072)), android.util.Base64.NO_WRAP)
                    "[Arquivo binário — ${formatBytes(bytes.size.toLong())}]\n\n$encoded\n\n(prévia em base64)"
                } else {
                    String(bytes, Charsets.UTF_8)
                }
            }.onFailure { previewError = it.message ?: "Falha ao ler o arquivo." }
        }
    }

    fun runFile(name: String) {
        val key = boardKey ?: return
        if (execRunning) return
        execName = name
        execRunning = true
        execResult = null
        execError = null
        stopFlag.set(false)
        scope.launch {
            val result = onExecuteFile(key, name, 30_000) { stopFlag.get() }
            execRunning = false
            result.onSuccess { execResult = it }.onFailure { execError = it.message ?: "Falha ao executar o arquivo." }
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
                    actionIconContentColor = TextSecondary,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                    }
                },
                title = {
                    Column {
                        Text("Arquivos da placa", style = MaterialTheme.typography.titleLarge)
                        Text(
                            board?.let { "${it.info?.board ?: it.title}  •  ${it.shortSerial}" } ?: "placa desconectada",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    if (board != null && board.isConnected) {
                        IconButton(onClick = {
                            localError = null
                            onRefresh(board.key)
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Atualizar arquivos")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 18.dp),
        ) {
            if (board == null || !board.isConnected) {
                Spacer(Modifier.height(16.dp))
                EmptyState(
                    iconRes = R.drawable.ic_usb,
                    title = "Placa desconectada",
                    text = "Volte para a aba Placas, conecte a ESP32-C3 e abra os arquivos novamente.",
                    actionLabel = "Voltar",
                    onAction = onBack,
                )
                return@Column
            }

            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = Surface1,
                    border = BorderStroke(1.dp, Stroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_folder), null, tint = Amber, modifier = Modifier.size(14.dp))
                        Text("/ (raiz do MicroPython)", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontFamily = FontFamily.Monospace)
                    }
                }
                Spacer(Modifier.weight(1f))
                CompactAction(
                    label = "Console",
                    iconRes = R.drawable.ic_terminal,
                    onClick = { onOpenConsole(board.key) },
                    tint = Mint,
                )
            }
            Spacer(Modifier.height(10.dp))

            InfoNote(
                text = "Toque em um arquivo para visualizar. Use ▶ para executar (até 30 s; dá para parar) ou a lixeira para apagar. O main.py roda sozinho no boot e o boot.py roda antes dele.",
                accent = Sky,
            )
            if (localError != null) {
                Spacer(Modifier.height(8.dp))
                Text(localError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Red)
            }
            if (board.filesError != null) {
                Spacer(Modifier.height(8.dp))
                Text(board.filesError, style = MaterialTheme.typography.bodySmall, color = Red)
            }
            Spacer(Modifier.height(10.dp))

            if (board.filesLoading) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Mint, strokeWidth = 2.dp)
                    Spacer(Modifier.width(9.dp))
                    Text("Lendo arquivos da placa…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }

            if (!board.filesLoading && board.files.isEmpty()) {
                EmptyState(
                    iconRes = R.drawable.ic_folder,
                    title = "Nenhum arquivo encontrado",
                    text = "A placa respondeu, mas não há arquivos na raiz. Toque em atualizar ou envie um projeto pela aba Projetos.",
                    actionLabel = "Atualizar",
                    onAction = { onRefresh(board.key) },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(board.files.size) { index ->
                        val file = board.files[index]
                        Surface(
                            onClick = { if (!file.isDirectory) openPreview(file.name) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Surface1,
                            border = BorderStroke(1.dp, Stroke),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBadge(
                                    iconRes = if (file.isDirectory) R.drawable.ic_folder else R.drawable.ic_code,
                                    tint = if (file.isDirectory) Sky else Mint,
                                    background = if (file.isDirectory) SkyDeep else MintDeep,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        file.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (file.isDirectory) "pasta" else formatBytes(file.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                if (!file.isDirectory) {
                                    IconButton(onClick = { runFile(file.name) }, modifier = Modifier.size(38.dp)) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Executar ${file.name}", tint = Mint)
                                    }
                                }
                                IconButton(onClick = { deleteTarget = file.name }, modifier = Modifier.size(38.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Excluir ${file.name}", tint = TextSecondary, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Prévia do arquivo
    previewName?.let { name ->
        AlertDialog(
            onDismissRequest = { previewName = null },
            containerColor = BgElevated,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                ) {
                    when {
                        previewLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Mint, strokeWidth = 2.dp)
                            Spacer(Modifier.width(9.dp))
                            Text("Lendo da placa…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        previewError != null -> Text(
                            previewError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = Red,
                        )
                        else -> Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TerminalBg,
                            border = BorderStroke(1.dp, StrokeSoft),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                previewContent.ifEmpty { "(arquivo vazio)" },
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.5.sp,
                                    lineHeight = 17.sp,
                                    color = TerminalText,
                                ),
                                modifier = Modifier.padding(11.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewName = null }) { Text("Fechar", color = Mint) }
            },
        )
    }

    // Execução de arquivo
    execName?.let { name ->
        if (execRunning || execResult != null || execError != null) {
            AlertDialog(
                onDismissRequest = {
                    if (!execRunning) {
                        execName = null
                        execResult = null
                        execError = null
                    }
                },
                containerColor = BgElevated,
                shape = RoundedCornerShape(24.dp),
                title = {
                    Text(
                        if (execRunning) "Executando $name" else "Saída — $name",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        if (execRunning) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Mint, strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Aguardando a placa… Scripts com loop infinito só param com o botão Parar.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                        }
                        execError?.let { error ->
                            Text(error, style = MaterialTheme.typography.bodySmall, color = Red)
                        }
                        execResult?.let { result ->
                            val status = when {
                                result.interrupted -> "Interrompido pelo usuário"
                                result.timedOut -> "Tempo esgotado (30 s) — script interrompido"
                                result.error != null -> "Erro: ${result.error}"
                                result.stderr.isNotBlank() -> "Concluído com erros"
                                else -> "Concluído com sucesso"
                            }
                            val statusColor = when {
                                result.error != null || result.timedOut -> Red
                                result.interrupted || result.stderr.isNotBlank() -> Amber
                                else -> Mint
                            }
                            Text(status, style = MaterialTheme.typography.titleSmall, color = statusColor)
                            if (result.stdout.isNotBlank()) {
                                Text("SAÍDA", style = MaterialTheme.typography.labelSmall, color = TextMuted, fontWeight = FontWeight.Bold)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = TerminalBg,
                                    border = BorderStroke(1.dp, StrokeSoft),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        result.stdout.takeLast(6000),
                                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 17.sp, color = TerminalText),
                                        modifier = Modifier.padding(11.dp),
                                    )
                                }
                            }
                            val errorText = result.stderr.ifBlank { result.error.orEmpty() }
                            if (errorText.isNotBlank()) {
                                Text("ERROS", style = MaterialTheme.typography.labelSmall, color = TextMuted, fontWeight = FontWeight.Bold)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = RedDeep.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, Red.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        errorText.takeLast(6000),
                                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 17.sp, color = Color(0xFFFFB4B4)),
                                        modifier = Modifier.padding(11.dp),
                                    )
                                }
                            }
                            if (result.stdout.isBlank() && errorText.isBlank()) {
                                Text("(o arquivo terminou sem imprimir nada)", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                        }
                    }
                },
                confirmButton = {
                    if (execRunning) {
                        Button(
                            onClick = {
                                stopFlag.set(true)
                                onInterrupt(boardKey ?: "")
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color(0xFF2A0608)),
                        ) {
                            Icon(painterResource(R.drawable.ic_stop), null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Parar")
                        }
                    } else {
                        Button(
                            onClick = {
                                execName = null
                                execResult = null
                                execError = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                        ) { Text("Fechar") }
                    }
                },
            )
        }
    }

    deleteTarget?.let { name ->
        ConfirmDialog(
            title = "Excluir $name?",
            text = "O arquivo será apagado permanentemente da placa. Se for main.py ou boot.py, o código pode deixar de rodar no próximo boot.",
            confirmLabel = "Excluir",
            destructive = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                val key = boardKey ?: return@ConfirmDialog
                scope.launch {
                    onDeleteFile(key, name).onFailure { localError = it.message ?: "Falha ao excluir $name." }
                }
            },
        )
    }
}
