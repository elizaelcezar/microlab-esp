package app.microlab.esp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.data.Project
import app.microlab.esp.diag.LogEntry
import app.microlab.esp.diag.LogLevel

@Composable
fun HomeScreen(
    boards: Map<String, BoardUi>,
    projects: List<Project>,
    officialFirmware: FirmwareInfo,
    onOpenBoards: () -> Unit,
    onOpenProject: (String) -> Unit,
    onCreateProject: (String, String, String) -> String,
    onOpenConsole: (String?) -> Unit,
    onOpenFirmware: (String?) -> Unit,
    onOpenGuide: () -> Unit,
    diagnostics: List<LogEntry>,
    onOpenLogs: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    var showNewProject by remember { mutableStateOf(false) }
    val connected = boards.values.filter { it.isConnected }
    val microPython = boards.values.count { it.hasMicroPython }
    val firstConnected = connected.firstOrNull()
    val errorCount = diagnostics.count { it.level == LogLevel.ERROR }
    val warnCount = diagnostics.count { it.level == LogLevel.WARN }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Cabeçalho da marca
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp))
                        .background(Brush.linearGradient(listOf(Mint, Color(0xFF2BB58B)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_memory),
                        contentDescription = null,
                        tint = Color(0xFF04241A),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "MicroLab ESP",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "MicroPython • ESP32-C3",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    onClick = onOpenLogs,
                    shape = CircleShape,
                    color = Surface1,
                    border = BorderStroke(1.dp, if (errorCount > 0) Red.copy(alpha = 0.5f) else StrokeSoft),
                ) {
                    Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(R.drawable.ic_terminal),
                            contentDescription = "Abrir diagnóstico e logs",
                            tint = if (errorCount > 0) Red else TextSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Pill("Offline", fg = Mint, bg = MintDeep, dotColor = Mint)
            }
        }

        // Resumo compacto
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = Surface1,
                border = BorderStroke(1.dp, StrokeSoft),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Visão geral", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Pill(officialFirmware.version, fg = Mint, bg = MintDeep, iconRes = R.drawable.ic_flash)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OverviewMetric(
                            value = "${connected.size}",
                            label = if (connected.size == 1) "conectada" else "conectadas",
                            modifier = Modifier.weight(1f),
                        )
                        OverviewDivider()
                        OverviewMetric(
                            value = "${projects.size}",
                            label = if (projects.size == 1) "projeto" else "projetos",
                            modifier = Modifier.weight(1f),
                        )
                        OverviewDivider()
                        OverviewMetric(
                            value = "$microPython",
                            label = "MicroPython",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Guia animado de conexão
        item {
            Surface(
                onClick = onOpenGuide,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = Surface1,
                border = BorderStroke(1.dp, StrokeSoft),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(
                        iconRes = R.drawable.ic_usb,
                        tint = Mint,
                        background = MintDeep,
                        size = 34.dp,
                        iconSize = 17.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Como conectar a ESP32-C3",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Guia animado em 5 passos",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Abrir guia animado",
                        tint = Mint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // Ações rápidas em grade 2x2
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionCard(
                        iconRes = R.drawable.ic_usb,
                        title = "Conectar placa",
                        accent = Mint,
                        onClick = onOpenBoards,
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionCard(
                        iconRes = R.drawable.ic_code,
                        title = "Novo projeto",
                        accent = Sky,
                        onClick = { showNewProject = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionCard(
                        iconRes = R.drawable.ic_flash,
                        title = "Gravar MicroPython",
                        accent = Amber,
                        onClick = { onOpenFirmware(firstConnected?.key) },
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionCard(
                        iconRes = R.drawable.ic_terminal,
                        title = "Console REPL",
                        accent = Violet,
                        onClick = { onOpenConsole(firstConnected?.key) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Placas
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeSectionHeader(
                    title = "Placas",
                    subtitle = if (boards.isEmpty()) {
                        "Nenhuma placa USB detectada"
                    } else {
                        "${boards.size} dispositivo${if (boards.size == 1) "" else "s"} detectado${if (boards.size == 1) "" else "s"}"
                    },
                    trailing = {
                        if (boards.isNotEmpty()) {
                            SmallTextAction(label = "Ver todas", onClick = onOpenBoards)
                        }
                    },
                )
                if (boards.isEmpty()) {
                    BoardsEmptyCard(onOpenBoards = onOpenBoards, onOpenGuide = onOpenGuide)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        boards.values.take(2).forEach { board ->
                            HomeBoardRow(
                                board = board,
                                onClick = {
                                    if (board.hasMicroPython) onOpenConsole(board.key) else onOpenBoards()
                                },
                            )
                        }
                    }
                }
            }
        }

        // Projetos recentes
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HomeSectionHeader(
                    title = "Projetos recentes",
                    subtitle = if (projects.isEmpty()) {
                        "Nenhum salvo no celular"
                    } else {
                        "${projects.size} projeto${if (projects.size == 1) "" else "s"} salvo${if (projects.size == 1) "" else "s"}"
                    },
                    trailing = {
                        SmallTextAction(
                            label = "+ Novo",
                            onClick = { showNewProject = true },
                            tint = Mint,
                            background = MintDeep,
                        )
                    },
                )
                if (projects.isEmpty()) {
                    ProjectsEmptyCard(onCreate = { showNewProject = true })
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        projects.take(3).forEach { project ->
                            ProjectCard(
                                project = project,
                                boards = boards,
                                onClick = { onOpenProject(project.id) },
                            )
                        }
                    }
                }
            }
        }

        // Diagnóstico e logs (linha compacta)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = Surface1,
                border = BorderStroke(1.dp, if (errorCount > 0) Red.copy(alpha = 0.35f) else StrokeSoft),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(
                            iconRes = R.drawable.ic_terminal,
                            tint = if (errorCount > 0) Red else Mint,
                            background = if (errorCount > 0) RedDeep else MintDeep,
                            size = 32.dp,
                            iconSize = 16.dp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Diagnóstico",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                when {
                                    diagnostics.isEmpty() -> "Nenhum evento registrado"
                                    errorCount > 0 -> "$errorCount erro${if (errorCount > 1) "s" else ""} • $warnCount aviso${if (warnCount == 1) "" else "s"}"
                                    else -> "${diagnostics.size} evento${if (diagnostics.size == 1) "" else "s"} • $warnCount aviso${if (warnCount == 1) "" else "s"}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (errorCount > 0) Red else TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactAction(
                            label = "Abrir",
                            iconRes = R.drawable.ic_terminal,
                            onClick = onOpenLogs,
                            modifier = Modifier.weight(1f),
                            tint = Mint,
                        )
                        CompactAction(
                            label = "Copiar",
                            iconRes = R.drawable.ic_copy,
                            onClick = onCopyDiagnostics,
                            modifier = Modifier.weight(1f),
                            tint = Sky,
                        )
                    }
                }
            }
        }
    }

    if (showNewProject) {
        NewProjectDialog(
            onDismiss = { showNewProject = false },
            onCreate = { name, description, templateId ->
                showNewProject = false
                val id = onCreateProject(name, description, templateId)
                onOpenProject(id)
            },
        )
    }
}

@Composable
private fun OverviewMetric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = Mint, fontWeight = FontWeight.Bold)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OverviewDivider() {
    Box(Modifier.padding(horizontal = 8.dp).width(1.dp).height(26.dp).background(Stroke))
}

@Composable
private fun HomeSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
private fun SmallTextAction(
    label: String,
    onClick: () -> Unit,
    tint: Color = Mint,
    background: Color = Surface2,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = background,
        border = BorderStroke(1.dp, StrokeSoft),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun QuickActionCard(
    iconRes: Int,
    title: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp),
        shape = RoundedCornerShape(16.dp),
        color = Surface1,
        border = BorderStroke(1.dp, StrokeSoft),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                iconRes = iconRes,
                tint = accent,
                background = accent.copy(alpha = 0.12f),
                size = 32.dp,
                iconSize = 17.dp,
            )
            Spacer(Modifier.width(9.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BoardsEmptyCard(onOpenBoards: () -> Unit, onOpenGuide: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Surface1,
        border = BorderStroke(1.dp, StrokeSoft),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                IconBadge(
                    iconRes = R.drawable.ic_usb,
                    tint = Mint,
                    background = MintDeep,
                    size = 34.dp,
                    iconSize = 17.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Conecte sua ESP32-C3", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Use cabo USB-C de dados com adaptador OTG e permita o acesso USB quando o Android pedir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenBoards,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(11.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_usb), null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "Abrir Placas",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Surface(
                    onClick = onOpenGuide,
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(11.dp),
                    color = Surface2,
                    border = BorderStroke(1.dp, StrokeSoft),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Default.PlayArrow, null, tint = Mint, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "Ver guia",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectsEmptyCard(onCreate: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Surface1,
        border = BorderStroke(1.dp, StrokeSoft),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBadge(
                iconRes = R.drawable.ic_code,
                tint = Sky,
                background = SkyDeep,
                size = 34.dp,
                iconSize = 17.dp,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Nenhum projeto ainda", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(
                    "Crie a partir de um modelo pronto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onCreate,
                shape = RoundedCornerShape(10.dp),
                color = Mint,
            ) {
                Text(
                    "Criar",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF04241A),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeBoardRow(board: BoardUi, onClick: () -> Unit) {
    val dotColor = when {
        board.hasMicroPython -> Mint
        board.stage == BoardStage.CONNECTED -> Sky
        board.stage == BoardStage.CONNECTING -> Amber
        board.stage == BoardStage.ERROR -> Red
        else -> TextMuted
    }
    val status = when {
        board.hasMicroPython -> "MicroPython pronto"
        board.stage == BoardStage.CONNECTED -> "Conectada — sem MicroPython"
        board.stage == BoardStage.CONNECTING -> "Conectando…"
        board.stage == BoardStage.ERROR -> "Erro ao conectar"
        else -> "Disponível para conectar"
    }
    AppCard(onClick = onClick, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(if (board.hasMicroPython) MintDeep else Surface2),
                contentAlignment = Alignment.Center,
            ) {
                if (board.hasMicroPython) {
                    Text("Py", color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                } else {
                    Icon(painterResource(R.drawable.ic_usb), null, tint = dotColor, modifier = Modifier.size(17.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    board.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(Icons.Default.ArrowForward, contentDescription = null, tint = TextMuted, modifier = Modifier.size(17.dp))
        }
    }
}
