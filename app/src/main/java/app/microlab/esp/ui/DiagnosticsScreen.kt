package app.microlab.esp.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.diag.DiagnosticFilter
import app.microlab.esp.diag.LogEntry
import app.microlab.esp.diag.LogLevel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    entries: List<LogEntry>,
    onBack: () -> Unit,
    buildReport: (DiagnosticFilter) -> String,
    onClear: () -> Unit,
) {
    val context = LocalContext.current
    var errorsOnly by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val errorCount = entries.count { it.level == LogLevel.ERROR }
    val warnCount = entries.count { it.level == LogLevel.WARN }
    val filter = if (errorsOnly) DiagnosticFilter.ERRORS else DiagnosticFilter.ALL
    val visible = remember(entries, errorsOnly) {
        val base = if (errorsOnly) entries.filter { it.level == LogLevel.ERROR } else entries
        base.reversed()
    }

    fun reportFor(selectedFilter: DiagnosticFilter): String = buildReport(selectedFilter)

    fun copyReport(selectedFilter: DiagnosticFilter) {
        val text = reportFor(selectedFilter)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("MicroLab ESP — diagnóstico", text))
        Toast.makeText(context, "Diagnóstico copiado! Agora é só colar no chat.", Toast.LENGTH_LONG).show()
    }

    fun shareReport(selectedFilter: DiagnosticFilter) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Diagnóstico MicroLab ESP")
            putExtra(Intent.EXTRA_TEXT, reportFor(selectedFilter))
        }
        runCatching { context.startActivity(Intent.createChooser(send, "Compartilhar diagnóstico")) }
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
                        Text("Diagnóstico & logs", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Copie e envie para o suporte analisar",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 18.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            AppCard(contentPadding = PaddingValues(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(iconRes = R.drawable.ic_terminal, tint = Mint, background = MintDeep, size = 40.dp, iconSize = 20.dp)
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Logs inteligentes", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${entries.size} evento${if (entries.size == 1) "" else "s"}  •  $errorCount erro${if (errorCount == 1) "" else "s"}  •  $warnCount aviso${if (warnCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (errorCount > 0) Red else TextSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    "O relatório copiado inclui versão do app, Android, modelo do celular, portas USB, estado das placas, firmware, últimas ações e stack traces — sem dados pessoais.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { copyReport(filter) },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_terminal), null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (errorsOnly) "Copiar erros" else "Copiar tudo", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { shareReport(filter) },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Stroke),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Default.Share, null, tint = Sky, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Compartilhar", color = TextPrimary, maxLines = 1)
                    }
                }
                if (errorCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { copyReport(DiagnosticFilter.ERRORS) },
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Red.copy(alpha = 0.45f)),
                    ) {
                        Text(
                            "Copiar somente os erros ($errorCount)",
                            color = Red,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { errorsOnly = false },
                    shape = RoundedCornerShape(50),
                    color = if (!errorsOnly) MintDeep else Surface1,
                    border = BorderStroke(1.dp, if (!errorsOnly) Mint.copy(alpha = 0.5f) else StrokeSoft),
                ) {
                    Text(
                        "Tudo (${entries.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!errorsOnly) Mint else TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { errorsOnly = true },
                    shape = RoundedCornerShape(50),
                    color = if (errorsOnly) RedDeep else Surface1,
                    border = BorderStroke(1.dp, if (errorsOnly) Red.copy(alpha = 0.5f) else StrokeSoft),
                ) {
                    Text(
                        "Só erros ($errorCount)",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (errorsOnly) Red else TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = { showClearConfirm = true },
                    enabled = entries.isNotEmpty(),
                ) {
                    Text("Limpar", color = if (entries.isNotEmpty()) TextSecondary else TextMuted, style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(Modifier.height(4.dp))

            if (visible.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                EmptyState(
                    iconRes = R.drawable.ic_terminal,
                    title = if (errorsOnly) "Nenhum erro registrado" else "Nenhum log ainda",
                    text = if (errorsOnly) {
                        "Nada deu errado até agora. Use “Tudo” para ver os eventos normais ou reproduza o problema para registrar um erro."
                    } else {
                        "Conecte uma placa, grave o firmware ou execute um projeto. Os eventos e erros aparecerão aqui prontos para copiar."
                    },
                    accent = if (errorsOnly) Amber else Mint,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visible.size) { index ->
                        LogEntryCard(visible[index])
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "Limpar todos os logs?",
            text = "Os eventos e erros registrados serão apagados. Se precisar enviar o diagnóstico, copie antes de limpar.",
            confirmLabel = "Limpar",
            destructive = true,
            onDismiss = { showClearConfirm = false },
            onConfirm = {
                showClearConfirm = false
                onClear()
            },
        )
    }
}

@Composable
private fun LogEntryCard(entry: LogEntry) {
    val levelText: String
    val fg: Color
    val bg: Color
    when (entry.level) {
        LogLevel.ERROR -> {
            levelText = "ERRO"; fg = Red; bg = RedDeep
        }
        LogLevel.WARN -> {
            levelText = "AVISO"; fg = Amber; bg = AmberDeep
        }
        LogLevel.INFO -> {
            levelText = "INFO"; fg = Sky; bg = SkyDeep
        }
        LogLevel.DEBUG -> {
            levelText = "DEBUG"; fg = TextMuted; bg = Surface2
        }
    }
    val time = remember(entry.timestamp) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.timestamp))
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Surface1,
        border = BorderStroke(1.dp, if (entry.level == LogLevel.ERROR) Red.copy(alpha = 0.35f) else Stroke),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Pill(levelText, fg = fg, bg = bg)
                Text(
                    entry.tag,
                    style = MaterialTheme.typography.labelSmall,
                    color = Mint,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    time,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.height(7.dp))
            Text(
                entry.message,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
            )
            val details = entry.details
            if (!details.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(9.dp),
                    color = TerminalBg,
                    border = BorderStroke(1.dp, StrokeSoft),
                ) {
                    val shown = if (details.length > 1400) {
                        details.take(1400) + "\n… (restante incluído no relatório copiado)"
                    } else {
                        details
                    }
                    Text(
                        shown,
                        style = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            lineHeight = 15.sp,
                            color = if (entry.level == LogLevel.ERROR) Color(0xFFFFC2C2) else TextSecondary,
                        ),
                        modifier = Modifier.padding(9.dp),
                        maxLines = 40,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
