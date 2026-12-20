package app.microlab.esp.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import app.microlab.esp.usb.PortInfo
import app.microlab.esp.usb.UsbPorts

@Composable
fun BoardsScreen(
    ports: List<PortInfo>,
    boards: Map<String, BoardUi>,
    onRefresh: () -> Unit,
    onConnect: (PortInfo) -> Unit,
    onDisconnect: (String) -> Unit,
    onOpenConsole: (String) -> Unit,
    onOpenFirmware: (String?) -> Unit,
    onOpenFiles: (String) -> Unit,
    onOpenGuide: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    val sortedBoards = boards.values.sortedWith(
        compareBy<BoardUi> {
            when (it.stage) {
                BoardStage.CONNECTED -> 0
                BoardStage.CONNECTING -> 1
                BoardStage.ERROR -> 2
                BoardStage.DISCONNECTED -> 3
            }
        }.thenBy { it.title }
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Placas", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "Conecte por USB-C com adaptador OTG",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Surface(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(12.dp),
                    color = Surface1,
                    border = BorderStroke(1.dp, Stroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Atualizar", tint = Mint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Atualizar", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
            }
        }

        if (sortedBoards.isEmpty()) {
            item {
                AppCard(contentPadding = PaddingValues(20.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        IconBadge(iconRes = R.drawable.ic_usb, tint = Mint, background = MintDeep, size = 50.dp, iconSize = 26.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Nenhuma placa detectada", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Conecte a ESP32-C3 Super Mini com um cabo USB-C de dados e um adaptador OTG. O Android deve mostrar um aviso de acesso USB.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                    ) {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Procurar placas")
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        onClick = onOpenGuide,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MintDeep,
                        border = BorderStroke(1.dp, Mint.copy(alpha = 0.3f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = Mint, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Ver guia animado de conexão",
                                style = MaterialTheme.typography.labelMedium,
                                color = Mint,
                            )
                        }
                    }
                }
            }
        } else {
            items(sortedBoards.size) { index ->
                val board = sortedBoards[index]
                val port = ports.firstOrNull { it.key == board.key }
                BoardCard(
                    board = board,
                    port = port,
                    onConnect = { port?.let(onConnect) },
                    onDisconnect = { onDisconnect(board.key) },
                    onOpenConsole = { onOpenConsole(board.key) },
                    onOpenFirmware = { onOpenFirmware(board.key) },
                    onOpenFiles = { onOpenFiles(board.key) },
                    onCopyDiagnostics = onCopyDiagnostics,
                )
            }
        }

        item {
            AppCard(color = BgElevated, borderColor = StrokeSoft, contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(iconRes = R.drawable.ic_memory, tint = Sky, background = SkyDeep, size = 36.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Dicas para a ESP32-C3 Super Mini", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                }
                Spacer(Modifier.height(10.dp))
                TipRow("Use cabo USB-C de dados (cabos só de carga não funcionam) e adaptador OTG.")
                TipRow("A USB Serial/JTAG é nativa: não precisa instalar driver no Android.")
                TipRow("LED onboard fica no GPIO 8 e acende em nível baixo (0).")
                TipRow("Se a placa não entrar em modo bootloader, segure BOOT, toque em RESET e solte BOOT.")
                TipRow("Várias placas podem ficar conectadas ao mesmo tempo por um hub USB-C.")
                Spacer(Modifier.height(8.dp))
                Surface(
                    onClick = onOpenGuide,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MintDeep,
                    border = BorderStroke(1.dp, Mint.copy(alpha = 0.3f)),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Default.PlayArrow, null, tint = Mint, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Ver guia animado de conexão",
                            style = MaterialTheme.typography.labelMedium,
                            color = Mint,
                        )
                    }
                }
            }
        }
    }
}

private data class StatusVisual(val text: String, val fg: Color, val bg: Color, val dot: Color)

@Composable
private fun TipRow(text: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text("•", color = Mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BoardCard(
    board: BoardUi,
    port: PortInfo?,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onOpenConsole: () -> Unit,
    onOpenFirmware: () -> Unit,
    onOpenFiles: () -> Unit,
    onCopyDiagnostics: () -> Unit,
) {
    val status = when {
        board.hasMicroPython -> StatusVisual("MicroPython", Mint, MintDeep, Mint)
        board.stage == BoardStage.CONNECTED -> StatusVisual("Conectada", Sky, SkyDeep, Sky)
        board.stage == BoardStage.CONNECTING -> StatusVisual("Conectando…", Amber, AmberDeep, Amber)
        board.stage == BoardStage.ERROR -> StatusVisual("Erro", Red, RedDeep, Red)
        else -> StatusVisual("Disponível", TextSecondary, Surface2, TextMuted)
    }

    AppCard(borderColor = if (board.isConnected) Mint.copy(alpha = 0.35f) else Stroke) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(
                iconRes = if (board.hasMicroPython) R.drawable.ic_code else R.drawable.ic_usb,
                tint = if (board.hasMicroPython) Mint else Sky,
                background = if (board.hasMicroPython) MintDeep else SkyDeep,
                size = 46.dp,
                iconSize = 23.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(board.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${UsbPorts.hexId(board.vendorId, board.productId)}  •  ${board.shortSerial}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Spacer(Modifier.width(8.dp))
            Pill(status.text, fg = status.fg, bg = status.bg, dotColor = status.dot)
        }

        if (board.message != null && board.stage != BoardStage.CONNECTED) {
            Spacer(Modifier.height(10.dp))
            Text(
                board.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (board.stage == BoardStage.ERROR) Red else TextSecondary,
            )
            if (board.stage == BoardStage.ERROR) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    onClick = onCopyDiagnostics,
                    shape = RoundedCornerShape(9.dp),
                    color = RedDeep,
                    border = BorderStroke(1.dp, Red.copy(alpha = 0.3f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(painterResource(R.drawable.ic_copy), null, tint = Red, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copiar diagnóstico", style = MaterialTheme.typography.labelSmall, color = Red)
                    }
                }
            }
        }

        val info = board.info
        if (board.hasMicroPython && info != null) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Pill(info.microPythonVersion, fg = Mint, bg = MintDeep)
                Pill(info.board, fg = Sky, bg = SkyDeep)
                info.freqHz?.let { Pill("${it / 1_000_000} MHz", fg = Violet, bg = VioletDeep) }
                info.freeMem?.let { Pill("RAM ${it / 1024} KB livre${if (it / 1024 == 1L) "" else "s"}", fg = Sky, bg = SkyDeep) }
                Pill("MAC ${info.macLabel}", fg = TextSecondary, bg = Surface2, iconRes = R.drawable.ic_memory)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Pronta para receber projetos, arquivos e comandos do console.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        } else if (board.stage == BoardStage.CONNECTED) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AmberDeep.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, Amber.copy(alpha = 0.3f)),
            ) {
                Text(
                    "A placa respondeu na USB, mas o MicroPython não foi detectado. Grave o firmware oficial para começar a programar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFD98A),
                    modifier = Modifier.padding(11.dp),
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        when {
            board.isConnected && info != null -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactAction(
                        label = "Console",
                        iconRes = R.drawable.ic_terminal,
                        onClick = onOpenConsole,
                        modifier = Modifier.weight(1f),
                        tint = Mint,
                    )
                    CompactAction(
                        label = "Arquivos",
                        iconRes = R.drawable.ic_folder,
                        onClick = onOpenFiles,
                        modifier = Modifier.weight(1f),
                        tint = Sky,
                    )
                    CompactAction(
                        label = "Gravar",
                        iconRes = R.drawable.ic_flash,
                        onClick = onOpenFirmware,
                        modifier = Modifier.weight(1f),
                        tint = Amber,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(
                        onClick = onDisconnect,
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Transparent,
                    ) {
                        Text(
                            "Desconectar",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        )
                    }
                }
            }

            board.isConnected -> {
                Button(
                    onClick = onOpenFirmware,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Color(0xFF2A1E00)),
                ) {
                    Icon(painterResource(R.drawable.ic_flash), null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Gravar MicroPython")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactAction(
                        label = "Console",
                        iconRes = R.drawable.ic_terminal,
                        onClick = onOpenConsole,
                        modifier = Modifier.weight(1f),
                        tint = Mint,
                    )
                    CompactAction(
                        label = "Desconectar",
                        iconRes = R.drawable.ic_stop,
                        onClick = onDisconnect,
                        modifier = Modifier.weight(1f),
                        tint = TextSecondary,
                    )
                }
            }

            board.stage == BoardStage.ERROR || board.stage == BoardStage.CONNECTING -> {
                Button(
                    onClick = onConnect,
                    enabled = board.stage != BoardStage.CONNECTING && port != null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) {
                    if (board.stage == BoardStage.CONNECTING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = Color(0xFF04241A),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Conectando…")
                    } else {
                        Icon(painterResource(R.drawable.ic_usb), null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Tentar conectar novamente")
                    }
                }
            }

            else -> {
                Button(
                    onClick = onConnect,
                    enabled = port != null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) {
                    Icon(painterResource(R.drawable.ic_usb), null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (board.hasPermission) "Conectar" else "Permitir e conectar")
                }
            }
        }
    }
}
