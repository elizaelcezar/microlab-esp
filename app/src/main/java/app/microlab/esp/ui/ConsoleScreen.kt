package app.microlab.esp.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R

@Composable
fun ConsoleScreen(
    boards: Map<String, BoardUi>,
    selectedKey: String?,
    consoleText: String,
    onSelectBoard: (String) -> Unit,
    onSend: (String) -> Unit,
    onSendByte: (Int) -> Unit,
    onSoftReboot: () -> Unit,
    onClear: () -> Unit,
    onOpenBoards: () -> Unit,
) {
    val activeKey = selectedKey?.takeIf { boards.containsKey(it) }
        ?: boards.values.firstOrNull { it.isConnected }?.key
        ?: boards.keys.firstOrNull()
    val board = activeKey?.let { boards[it] }
    val connected = board?.isConnected == true
    var command by rememberSaveable { mutableStateOf("") }
    val scroll = rememberScrollState()
    val quickCommands = remember {
        listOf(
            "help()",
            "import os; print(os.listdir())",
            "import machine; print(machine.freq())",
            "import gc; print(gc.mem_free())",
            "import sys; print(sys.version)",
        )
    }

    LaunchedEffect(consoleText.length, activeKey) {
        runCatching { scroll.scrollTo(scroll.maxValue) }
    }

    fun sendCommand() {
        if (connected && command.isNotBlank()) {
            onSend(command)
            command = ""
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding()
            .imePadding().padding(horizontal = 18.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Console", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "REPL MicroPython ao vivo pela USB",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            if (board != null) {
                Pill(
                    text = when {
                        board.hasMicroPython -> "REPL ativo"
                        board.isConnected -> "Conectada"
                        else -> "Desconectada"
                    },
                    fg = when {
                        board.hasMicroPython -> Mint
                        board.isConnected -> Sky
                        else -> TextMuted
                    },
                    bg = when {
                        board.hasMicroPython -> MintDeep
                        board.isConnected -> SkyDeep
                        else -> Surface2
                    },
                    dotColor = when {
                        board.hasMicroPython -> Mint
                        board.isConnected -> Sky
                        else -> TextMuted
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        if (boards.isEmpty()) {
            EmptyState(
                iconRes = R.drawable.ic_terminal,
                title = "Nenhuma placa conectada",
                text = "Conecte sua ESP32-C3 na aba Placas e toque em Conectar. Depois volte aqui para conversar com o REPL do MicroPython.",
                actionLabel = "Abrir Placas",
                onAction = onOpenBoards,
            )
            return@Column
        }

        // Seletor de placa
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            boards.values.forEach { b ->
                val selected = b.key == activeKey
                Surface(
                    onClick = { onSelectBoard(b.key) },
                    shape = RoundedCornerShape(11.dp),
                    color = if (selected) MintDeep else Surface1,
                    border = BorderStroke(1.dp, if (selected) Mint.copy(alpha = 0.5f) else Stroke),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(if (b.hasMicroPython) Mint else if (b.isConnected) Sky else TextMuted)
                        )
                        Text(
                            b.info?.let { "${it.board} • ${b.shortSerial}" } ?: b.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) Mint else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        // Terminal
        Surface(
            modifier = Modifier.fillMaxWidth().weight(1f),
            shape = RoundedCornerShape(18.dp),
            color = TerminalBg,
            border = BorderStroke(1.dp, Stroke),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 13.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(if (connected) Mint else TextMuted)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        board?.let { (it.info?.board ?: it.title) + "  •  " + it.shortSerial } ?: "Console",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("Limpar", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 13.dp, vertical = 8.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = consoleText.ifEmpty {
                                when {
                                    !connected -> "Placa selecionada não está conectada.\nUse a aba Placas para conectar ou troque de placa acima."
                                    board?.hasMicroPython == false -> "Conectada, mas sem resposta do MicroPython.\nGrave o firmware na aba Placas para usar o console."
                                    else -> "MicroPython pronto.\nDigite um comando abaixo ou toque em help().\n\nEx.: print(\"Olá, ESP32!\")"
                                }
                            },
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = if (consoleText.isEmpty()) TextMuted else TerminalText,
                            ),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Teclas de controle
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KeyButton("Ctrl-C", enabled = connected, tint = Color(0xFFFFB4B4), onClick = { onSendByte(3) })
            KeyButton("Ctrl-D", enabled = connected, tint = Sky, onClick = { onSendByte(4) })
            KeyButton("Ctrl-B", enabled = connected, tint = Mint, onClick = { onSendByte(2) })
            KeyButton("Ctrl-A", enabled = connected, tint = Amber, onClick = { onSendByte(1) })
            KeyButton("Soft reboot", enabled = connected, tint = Violet, onClick = onSoftReboot)
        }
        Spacer(Modifier.height(7.dp))

        // Comandos rápidos
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            quickCommands.forEach { cmd ->
                Surface(
                    onClick = { if (connected) onSend(cmd) },
                    enabled = connected,
                    shape = RoundedCornerShape(9.dp),
                    color = Surface1,
                    border = BorderStroke(1.dp, StrokeSoft),
                ) {
                    Text(
                        cmd,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connected) TextSecondary else TextMuted,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        // Entrada
        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            enabled = connected,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Digite um comando MicroPython…", style = MaterialTheme.typography.bodyMedium) },
            singleLine = true,
            colors = labTextFieldColors(),
            shape = RoundedCornerShape(14.dp),
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = TextPrimary),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { sendCommand() }),
            trailingIcon = {
                IconButton(onClick = { sendCommand() }, enabled = connected && command.isNotBlank()) {
                    Icon(
                        Icons.Default.Send,
                        contentDescription = "Enviar comando",
                        tint = if (connected && command.isNotBlank()) Mint else TextMuted,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Ctrl-C interrompe scripts  •  Ctrl-D no REPL amigável faz soft reboot  •  Ctrl-B sai do Raw REPL",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, tint: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(9.dp),
        color = if (enabled) tint.copy(alpha = 0.1f) else Surface1,
        border = BorderStroke(1.dp, if (enabled) tint.copy(alpha = 0.28f) else StrokeSoft),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) tint else TextMuted,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
        )
    }
}
