package app.microlab.esp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.data.Project
import app.microlab.esp.data.ProjectDevice
import app.microlab.esp.data.Templates
import java.util.Locale

private data class FileChip(val name: String, val selected: Boolean)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    project: Project?,
    boards: Map<String, BoardUi>,
    runState: ProjectRunState,
    onBack: () -> Unit,
    onOpenBoards: () -> Unit,
    onUpdateMeta: (String, String) -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onUpdateFile: (String, String) -> Unit,
    onAddFile: (String) -> String?,
    onDeleteFile: (String) -> Unit,
    onToggleDevice: (String) -> Unit,
    onUpdateDevice: (String, String, String) -> Unit,
    onDeploy: (Boolean) -> Unit,
    onRunMain: () -> Unit,
    onStopRun: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    if (project == null) {
        Scaffold(containerColor = Bg) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Projeto não encontrado", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onBack, shape = RoundedCornerShape(12.dp)) { Text("Voltar") }
            }
        }
        return
    }

    var tab by rememberSaveable(project.id) { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var showEditMeta by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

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
                        Text(
                            project.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${project.files.size} arquivo${if (project.files.size == 1) "" else "s"}  •  ${project.devices.size} placa${if (project.devices.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Mais opções")
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = Surface2,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Editar nome e descrição", color = TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    showEditMeta = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Duplicar projeto", color = TextPrimary) },
                                onClick = {
                                    menuOpen = false
                                    onDuplicate()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Excluir projeto", color = Red) },
                                onClick = {
                                    menuOpen = false
                                    showDeleteConfirm = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            SegmentTabs(
                labels = listOf("Código", "Placas", "Executar"),
                selected = tab,
                onSelect = { tab = it },
            )
            when (tab) {
                0 -> CodeTab(
                    project = project,
                    onUpdateFile = onUpdateFile,
                    onAddFile = onAddFile,
                    onDeleteFile = onDeleteFile,
                    onSend = {
                        tab = 2
                        onDeploy(false)
                    },
                )
                1 -> DevicesTab(
                    project = project,
                    boards = boards,
                    onOpenBoards = onOpenBoards,
                    onToggleDevice = onToggleDevice,
                    onUpdateDevice = onUpdateDevice,
                )
                else -> RunTab(
                    project = project,
                    boards = boards,
                    runState = runState,
                    onGoDevices = { tab = 1 },
                    onDeploy = onDeploy,
                    onRunMain = onRunMain,
                    onStopRun = onStopRun,
                    onCopyDiagnostics = onCopyDiagnostics,
                )
            }
        }
    }

    if (showEditMeta) {
        var name by remember { mutableStateOf(project.name) }
        var description by remember { mutableStateOf(project.description) }
        AlertDialog(
            onDismissRequest = { showEditMeta = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Editar projeto", style = MaterialTheme.typography.titleLarge, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nome") },
                        singleLine = true,
                        colors = labTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Descrição") },
                        colors = labTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEditMeta = false
                        onUpdateMeta(name, description)
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { showEditMeta = false }) { Text("Cancelar", color = TextSecondary) }
            },
        )
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "Excluir projeto?",
            text = "O projeto '${project.name}' e seus arquivos serão apagados do celular. Isso não remove os arquivos das placas.",
            confirmLabel = "Excluir",
            destructive = true,
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
        )
    }
}

@Composable
private fun SegmentTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(Surface1).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val isSelected = index == selected
            Surface(
                onClick = { onSelect(index) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = if (isSelected) MintDeep else Color.Transparent,
                border = if (isSelected) BorderStroke(1.dp, Mint.copy(alpha = 0.35f)) else null,
            ) {
                Box(Modifier.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) Mint else TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeTab(
    project: Project,
    onUpdateFile: (String, String) -> Unit,
    onAddFile: (String) -> String?,
    onDeleteFile: (String) -> Unit,
    onSend: () -> Unit,
) {
    var selectedFile by rememberSaveable(project.id) {
        mutableStateOf(project.files.firstOrNull { it.name == "main.py" }?.name ?: project.files.firstOrNull()?.name.orEmpty())
    }
    LaunchedEffect(project.files) {
        if (project.files.none { it.name == selectedFile }) {
            selectedFile = project.files.firstOrNull()?.name.orEmpty()
        }
    }
    val file = project.files.firstOrNull { it.name == selectedFile }
    var editorText by remember(project.id) { mutableStateOf(file?.content.orEmpty()) }
    LaunchedEffect(selectedFile, file?.name) {
        editorText = file?.content.orEmpty()
    }
    var showAddFile by remember { mutableStateOf(false) }
    var fileToDelete by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
        // Arquivos
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            project.files.forEach { f ->
                val isSelected = f.name == selectedFile
                Surface(
                    onClick = { selectedFile = f.name },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MintDeep else Surface1,
                    border = BorderStroke(1.dp, if (isSelected) Mint.copy(alpha = 0.5f) else StrokeSoft),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_code),
                            contentDescription = null,
                            tint = if (isSelected) Mint else TextMuted,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            f.name,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) Mint else TextSecondary,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
            Surface(
                onClick = { showAddFile = true },
                shape = RoundedCornerShape(10.dp),
                color = Surface1,
                border = BorderStroke(1.dp, Stroke),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = Mint, modifier = Modifier.size(13.dp))
                    Text("Arquivo", style = MaterialTheme.typography.labelMedium, color = Mint)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Cabeçalho do arquivo atual
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                file?.name ?: "sem arquivo",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontFamily = FontFamily.Monospace,
            )
            Spacer(Modifier.width(8.dp))
            val lines = if (editorText.isEmpty()) 0 else editorText.count { it == '\n' } + 1
            Text(
                "$lines linha${if (lines == 1) "" else "s"}  •  ${editorText.length} caracteres  •  salvo automaticamente",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (project.files.size > 1 && file != null) {
                IconButton(
                    onClick = { fileToDelete = file.name },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Excluir arquivo", tint = TextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Snippets
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Inserir:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Templates.snippets.forEach { (label, code) ->
                Surface(
                    onClick = {
                        val current = editorText
                        val prefix = if (current.isEmpty() || current.endsWith("\n")) "" else "\n"
                        val updated = current + prefix + code
                        editorText = updated
                        file?.let { onUpdateFile(it.name, updated) }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = Surface1,
                    border = BorderStroke(1.dp, StrokeSoft),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Sky,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // Editor
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp, vertical = 6.dp),
            shape = RoundedCornerShape(16.dp),
            color = TerminalBg,
            border = BorderStroke(1.dp, Stroke),
        ) {
            BasicTextField(
                value = editorText,
                onValueChange = { newValue ->
                    editorText = newValue
                    file?.let { onUpdateFile(it.name, newValue) }
                },
                modifier = Modifier.fillMaxSize().padding(13.dp),
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TerminalText,
                ),
                cursorBrush = SolidColor(Mint),
                keyboardOptions = KeyboardOptions(
                    autoCorrectEnabled = false,
                    capitalization = KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Ascii,
                ),
                decorationBox = { innerTextField ->
                    Box(Modifier.fillMaxSize()) {
                        if (editorText.isEmpty()) {
                            Text(
                                "# Escreva seu código MicroPython aqui…",
                                style = TextStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = TextMuted,
                                ),
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }

        Button(
            onClick = onSend,
            enabled = file != null,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
        ) {
            Icon(painterResource(R.drawable.ic_flash), contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(8.dp))
            Text("Enviar para as placas", fontWeight = FontWeight.SemiBold)
        }
    }

    if (showAddFile) {
        var newName by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showAddFile = false },
            containerColor = BgElevated,
            shape = RoundedCornerShape(24.dp),
            title = { Text("Novo arquivo", style = MaterialTheme.typography.titleLarge, color = TextPrimary) },
            text = {
                Column {
                    Text(
                        "O arquivo fica na raiz do MicroPython, junto com o main.py.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            error = null
                        },
                        label = { Text("Nome do arquivo") },
                        placeholder = { Text("ex.: sensor.py") },
                        singleLine = true,
                        isError = error != null,
                        colors = labTextFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(error.orEmpty(), style = MaterialTheme.typography.bodySmall, color = Red)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newName.trim()
                        val err = onAddFile(name)
                        if (err == null) {
                            showAddFile = false
                            selectedFile = name
                        } else {
                            error = err
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) { Text("Adicionar") }
            },
            dismissButton = {
                TextButton(onClick = { showAddFile = false }) { Text("Cancelar", color = TextSecondary) }
            },
        )
    }

    fileToDelete?.let { name ->
        ConfirmDialog(
            title = "Excluir $name?",
            text = "O arquivo será removido do projeto no celular. Se quiser, ele continua na placa até o próximo envio.",
            confirmLabel = "Excluir",
            destructive = true,
            onDismiss = { fileToDelete = null },
            onConfirm = {
                fileToDelete = null
                onDeleteFile(name)
            },
        )
    }
}

@Composable
private fun DevicesTab(
    project: Project,
    boards: Map<String, BoardUi>,
    onOpenBoards: () -> Unit,
    onToggleDevice: (String) -> Unit,
    onUpdateDevice: (String, String, String) -> Unit,
) {
    val connectedBoards = boards.values.filter { it.isConnected }
    val offline = project.devices.filter { boards[it.deviceKey]?.isConnected != true }
    val roles = listOf("principal", "sensor", "atuador", "mestre")

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoNote(
            title = "Projeto com uma ou várias placas",
            text = "Ative as placas que devem participar. Cada uma recebe todos os arquivos do projeto + um device_config.py com ALIAS e ROLE próprios — use import device_config no código.",
            accent = Mint,
        )

        if (boards.isEmpty()) {
            AppCard(contentPadding = PaddingValues(18.dp)) {
                Text("Nenhuma placa conectada", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Conecte sua ESP32-C3 na aba Placas e toque em Conectar para poder associá-la a este projeto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onOpenBoards,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) { Text("Abrir Placas") }
            }
        } else {
            SectionHeader(
                title = "Placas conectadas",
                subtitle = "${connectedBoards.size} pronta${if (connectedBoards.size == 1) "" else "s"} para associar",
            )
            boards.values.forEach { board ->
                val device = project.device(board.key)
                val editable = device != null && board.isConnected
                AppCard(
                    borderColor = if (editable) Mint.copy(alpha = 0.4f) else Stroke,
                    contentPadding = PaddingValues(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(
                            iconRes = if (board.hasMicroPython) R.drawable.ic_code else R.drawable.ic_usb,
                            tint = if (board.hasMicroPython) Mint else Sky,
                            background = if (board.hasMicroPython) MintDeep else SkyDeep,
                            size = 38.dp,
                            iconSize = 19.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(board.title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                when {
                                    board.hasMicroPython -> "MicroPython pronto"
                                    board.stage == BoardStage.CONNECTED -> "Sem MicroPython — grave o firmware"
                                    board.stage == BoardStage.CONNECTING -> "Conectando…"
                                    else -> "Conecte a placa para associar"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (board.hasMicroPython) Mint else TextSecondary,
                            )
                        }
                        Switch(
                            checked = device != null,
                            onCheckedChange = { if (board.isConnected) onToggleDevice(board.key) },
                            enabled = board.isConnected,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color(0xFF04241A),
                                checkedTrackColor = Mint,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = Surface3,
                                uncheckedBorderColor = Stroke,
                                disabledCheckedTrackColor = Mint.copy(alpha = 0.3f),
                                disabledUncheckedTrackColor = Surface2,
                            ),
                        )
                    }
                    if (editable && device != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = device.alias,
                                onValueChange = { onUpdateDevice(board.key, it, device.role) },
                                label = { Text("Apelido (ALIAS)", style = MaterialTheme.typography.labelSmall) },
                                singleLine = true,
                                colors = labTextFieldColors(),
                                shape = RoundedCornerShape(10.dp),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = device.role,
                                onValueChange = { onUpdateDevice(board.key, device.alias, it) },
                                label = { Text("Papel (ROLE)", style = MaterialTheme.typography.labelSmall) },
                                singleLine = true,
                                colors = labTextFieldColors(),
                                shape = RoundedCornerShape(10.dp),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            roles.forEach { role ->
                                val selected = device.role.equals(role, ignoreCase = true)
                                Surface(
                                    onClick = { onUpdateDevice(board.key, device.alias, role) },
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MintDeep else Surface2,
                                    border = BorderStroke(1.dp, if (selected) Mint.copy(alpha = 0.5f) else StrokeSoft),
                                ) {
                                    Text(
                                        role,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Mint else TextSecondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (offline.isNotEmpty()) {
            SectionHeader(
                title = "Associadas, mas offline",
                subtitle = "Conecte estas placas para enviar o projeto",
            )
            offline.forEach { device ->
                AppCard(contentPadding = PaddingValues(14.dp), borderColor = Amber.copy(alpha = 0.25f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Amber))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(device.alias.ifBlank { "placa" }, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text(
                                "papel: ${device.role}  •  ${device.deviceKey.take(22)}${if (device.deviceKey.length > 22) "…" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Surface(
                            onClick = { onToggleDevice(device.deviceKey) },
                            shape = RoundedCornerShape(9.dp),
                            color = RedDeep,
                            border = BorderStroke(1.dp, Red.copy(alpha = 0.3f)),
                        ) {
                            Text(
                                "Remover",
                                style = MaterialTheme.typography.labelSmall,
                                color = Red,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        AppCard(color = BgElevated, borderColor = StrokeSoft, contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(iconRes = R.drawable.ic_code, tint = Violet, background = VioletDeep, size = 32.dp, iconSize = 16.dp)
                Spacer(Modifier.width(9.dp))
                Text("device_config.py (gerado no envio)", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TerminalBg,
                border = BorderStroke(1.dp, StrokeSoft),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    "import device_config\nprint(device_config.ALIAS, device_config.ROLE)",
                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp, color = TerminalText),
                    modifier = Modifier.padding(11.dp),
                )
            }
        }
    }
}

@Composable
private fun RunTab(
    project: Project,
    boards: Map<String, BoardUi>,
    runState: ProjectRunState,
    onGoDevices: () -> Unit,
    onDeploy: (Boolean) -> Unit,
    onRunMain: () -> Unit,
    onStopRun: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    val hasOnlineTarget = project.devices.any { boards[it.deviceKey]?.isConnected == true }
    val logScroll = rememberScrollState()
    LaunchedEffect(runState.logs.size) {
        if (runState.logs.isNotEmpty()) runCatching { logScroll.animateScrollTo(logScroll.maxValue) }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (project.devices.isEmpty()) {
                AppCard(contentPadding = PaddingValues(18.dp)) {
                    Text("Adicione placas ao projeto", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Associe uma ou mais placas na aba Placas para enviar os arquivos e executar o main.py.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onGoDevices,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                    ) { Text("Adicionar placas") }
                }
            } else {
                SectionHeader(
                    title = "Placas do projeto",
                    subtitle = if (hasOnlineTarget) "Prontas para receber e executar" else "Nenhuma placa conectada agora",
                )
                project.devices.forEach { device ->
                    val board = boards[device.deviceKey]
                    val online = board?.isConnected == true
                    AppCard(contentPadding = PaddingValues(13.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (online) Mint else TextMuted))
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(device.alias.ifBlank { "placa" }, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    "${device.role.ifBlank { "principal" }}  •  ${board?.title ?: "placa não conectada"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Pill(
                                text = if (online) "pronta" else "offline",
                                fg = if (online) Mint else TextMuted,
                                bg = if (online) MintDeep else Surface2,
                                dotColor = if (online) Mint else TextMuted,
                            )
                        }
                    }
                }
            }

            if (runState.logs.isNotEmpty()) {
                SectionHeader(title = "Atividade")
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = TerminalBg,
                    border = BorderStroke(1.dp, Stroke),
                ) {
                    Text(
                        runState.logs.joinToString("\n"),
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = TextSecondary,
                        ),
                        modifier = Modifier.verticalScroll(logScroll).padding(11.dp),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(
                        onClick = onCopyDiagnostics,
                        shape = RoundedCornerShape(10.dp),
                        color = Surface2,
                        border = BorderStroke(1.dp, Stroke),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_copy),
                                contentDescription = null,
                                tint = Sky,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar diagnóstico", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        }
                    }
                }
            }

            if (runState.outputs.isNotEmpty()) {
                SectionHeader(title = "Saída das placas")
                runState.outputs.forEach { (_, out) ->
                    OutputCard(out)
                }
            }

            if (runState.outputs.isEmpty() && project.devices.isNotEmpty()) {
                InfoNote(
                    title = "Como funciona",
                    text = "Executar main.py agora: envia o projeto e roda o código pelo console (até 60 s, com botão Parar). " +
                        "Enviar e reiniciar: envia e reinicia cada placa, deixando o main.py rodando sozinho no boot — ideal para várias placas ao mesmo tempo.",
                    accent = Sky,
                )
            }
        }

        // Ações fixas
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (runState.running && runState.mode == "run") {
                Button(
                    onClick = onStopRun,
                    enabled = hasOnlineTarget,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red, contentColor = Color(0xFF2A0608)),
                ) {
                    Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Parar execução", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = onRunMain,
                    enabled = !runState.running && hasOnlineTarget,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Mint,
                        contentColor = Color(0xFF04241A),
                        disabledContainerColor = Surface3,
                        disabledContentColor = TextMuted,
                    ),
                ) {
                    if (runState.running) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = TextMuted, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(if (runState.mode == "reboot") "Enviando e reiniciando…" else "Enviando…")
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Executar main.py agora", fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onDeploy(false) },
                        enabled = !runState.running && hasOnlineTarget,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Stroke),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Só enviar", color = if (!runState.running && hasOnlineTarget) TextPrimary else TextMuted, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onDeploy(true) },
                        enabled = !runState.running && hasOnlineTarget,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Stroke),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("Enviar e reiniciar", color = if (!runState.running && hasOnlineTarget) Mint else TextMuted, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputCard(out: BoardOutput) {
    val dotColor = when {
        out.running -> Amber
        out.ok == true -> Mint
        out.ok == false -> Red
        else -> TextMuted
    }
    AppCard(borderColor = dotColor.copy(alpha = 0.3f), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(out.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(out.status, style = MaterialTheme.typography.bodySmall, color = dotColor)
            }
            if (out.running) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Mint, strokeWidth = 2.dp)
            }
        }
        if (out.stdout.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            TerminalBlock(text = clipOutput(out.stdout), color = TerminalText)
        }
        if (out.stderr.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            TerminalBlock(text = clipOutput(out.stderr), color = Color(0xFFFFB4B4), background = RedDeep.copy(alpha = 0.45f))
        }
    }
}

@Composable
private fun TerminalBlock(text: String, color: Color, background: Color = TerminalBg) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = background,
        border = BorderStroke(1.dp, StrokeSoft),
    ) {
        Text(
            text,
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp, color = color),
            modifier = Modifier.padding(11.dp),
        )
    }
}

private fun clipOutput(text: String): String {
    if (text.length <= 6000) return text
    return "… (saída truncada, mostrando o final) …\n" + text.takeLast(6000)
}
