package app.microlab.esp.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as StrokeStyle
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.microlab.esp.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private data class GuideStepData(
    val title: String,
    val description: String,
    val tipTitle: String,
    val tip: String,
)

private val guideSteps = listOf(
    GuideStepData(
        title = "1. Use o cabo certo",
        description = "Conecte uma ponta do cabo USB-C ao celular (ou ao adaptador OTG) e a outra à porta USB-C da ESP32-C3 Super Mini. O LED da placa acende assim que ela recebe energia.",
        tipTitle = "Cabo de dados, não só de carga",
        tip = "Use um cabo USB-C que transmita dados + adaptador OTG. Cabos vendidos apenas para recarga não aparecem no app.",
    ),
    GuideStepData(
        title = "2. A placa é reconhecida na hora",
        description = "Assim que a placa é ligada, o Android detecta a USB Serial/JTAG nativa da ESP32-C3. Não precisa instalar driver, ativar Bluetooth nem usar nenhum aplicativo extra.",
        tipTitle = "Nenhum driver necessário",
        tip = "A ESP32-C3 Super Mini fala USB Serial/JTAG nativo (VID 303A:1001). O MicroLab ESP conversa direto com ela.",
    ),
    GuideStepData(
        title = "3. Permita o acesso USB",
        description = "O Android abre uma janela perguntando se o MicroLab ESP pode acessar o dispositivo USB. Toque em Permitir. Se aparecer “Sempre permitir para este dispositivo”, pode marcar.",
        tipTitle = "Não existe botão de parear!",
        tip = "A conexão é só essa permissão do Android. Não há código de pareamento, Bluetooth ou botão físico para apertar nesta etapa — basta tocar em Permitir.",
    ),
    GuideStepData(
        title = "4. Toque em Conectar no app",
        description = "Abra a aba Placas e toque em Conectar. O app testa o MicroPython e mostra “MicroPython pronto”. Se a placa for nova ou estiver vazia, toque em Gravar MicroPython para instalar o firmware oficial.",
        tipTitle = "Pronto para programar",
        tip = "Depois disso, use o Console para comandos ao vivo, os Projetos para enviar código e os Arquivos para ver o que está na placa. Para adicionar outra placa, é só repetir os passos 1 a 3.",
    ),
    GuideStepData(
        title = "5. E os botões BOOT e RESET?",
        description = "Você não precisa apertar nenhum botão para conectar ou parear. Eles só entram em ação se a gravação automática do firmware não conseguir colocar a placa em modo bootloader: segure BOOT, toque em RESET e solte BOOT.",
        tipTitle = "Somente para gravação manual",
        tip = "Com a placa em modo bootloader, ela aparece na lista de destino da tela de gravação. Toque em “Já está em modo bootloader — gravar agora”. O app grava, reinicia e já testa o MicroPython.",
    ),
)

private const val SCENE_W = 320f
private const val SCENE_H = 250f
private const val AUTO_ADVANCE_MS = 8000L
private const val ANIM_CYCLE_MS = 7200

private val ScenePcb = Color(0xFF261F54)
private val ScenePcbEdge = Color(0xFF7B6DE0)
private val SceneGold = Color(0xFFE2BE62)
private val SceneMetalLight = Color(0xFFDCE5E2)
private val SceneMetalDark = Color(0xFF99A8A4)
private val SceneScreen = Color(0xFF0B1915)
private val SceneCable = Color(0xFF33453F)
private val SceneCableShine = Color(0xFF63837A)

@Composable
fun GuideScreen(
    initialStep: Int = 0,
    firstRun: Boolean = false,
    onClose: () -> Unit,
    onFinish: (openBoards: Boolean) -> Unit,
) {
    var step by rememberSaveable { mutableIntStateOf(initialStep.coerceIn(0, guideSteps.lastIndex)) }
    var autoPlay by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(step, autoPlay) {
        if (autoPlay && step < guideSteps.lastIndex) {
            delay(AUTO_ADVANCE_MS)
            if (step < guideSteps.lastIndex) step += 1
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Bg).statusBarsPadding().navigationBarsPadding(),
    ) {
        // Cabeçalho
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Fechar guia", tint = TextPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text("Como conectar", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Text(
                    if (firstRun) "Guia rápido • ESP32-C3 Super Mini" else "Guia interativo • ESP32-C3 Super Mini",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Pill("${step + 1} de ${guideSteps.size}", fg = Mint, bg = MintDeep, dotColor = Mint)
        }

        // Ilustração animada
        key(step) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
                    .height(268.dp).clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF0E241D), Color(0xFF06110E))))
                    .border(1.dp, Color(0xFF25453B), RoundedCornerShape(24.dp)),
            ) {
                GuideIllustration(step = step, modifier = Modifier.fillMaxSize().padding(3.dp))
            }
        }

        // Texto do passo
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 6.dp),
        ) {
            Text(guideSteps[step].title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                guideSteps[step].description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                lineHeight = 21.sp,
            )
            Spacer(Modifier.height(12.dp))
            InfoNote(
                title = guideSteps[step].tipTitle,
                text = guideSteps[step].tip,
                accent = if (step == 2 || step == 4) Amber else Mint,
            )
        }

        // Indicadores + avanço automático
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            guideSteps.indices.forEach { index ->
                val active = index == step
                Box(
                    modifier = Modifier.padding(end = 6.dp).height(7.dp)
                        .width(if (active) 24.dp else 7.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            when {
                                active -> Mint
                                index < step -> Mint.copy(alpha = 0.45f)
                                else -> Surface3
                            }
                        )
                        .clickable { step = index },
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { autoPlay = !autoPlay }, modifier = Modifier.size(34.dp)) {
                if (autoPlay) {
                    Icon(
                        painterResource(R.drawable.ic_stop),
                        contentDescription = "Pausar avanço automático",
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                } else {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Retomar avanço automático",
                        tint = Mint,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }

        // Navegação
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step > 0) {
                OutlinedButton(
                    onClick = { step -= 1 },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Stroke),
                ) { Text("Voltar", color = TextPrimary) }
            } else if (!firstRun) {
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Stroke),
                ) { Text("Fechar", color = TextPrimary) }
            } else {
                Spacer(Modifier.weight(1f))
            }

            if (step < guideSteps.lastIndex) {
                Button(
                    onClick = { step += 1 },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) {
                    Text("Avançar", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            } else {
                OutlinedButton(
                    onClick = { onFinish(false) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Stroke),
                ) { Text("Concluir", color = TextPrimary) }
                Button(
                    onClick = { onFinish(true) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Color(0xFF04241A)),
                ) {
                    Icon(painterResource(R.drawable.ic_usb), contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir Placas", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Animação

@Composable
private fun GuideIllustration(step: Int, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "guia")
    val cycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = ANIM_CYCLE_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ciclo",
    )
    Canvas(modifier = modifier) {
        val scaleFactor = minOf(size.width / SCENE_W, size.height / SCENE_H)
        val offsetX = (size.width - SCENE_W * scaleFactor) / 2f
        val offsetY = (size.height - SCENE_H * scaleFactor) / 2f
        translate(offsetX, offsetY) {
            scale(scaleFactor, scaleFactor, pivot = Offset.Zero) {
                drawBackdrop()
                if (step == 4) drawBootloaderScene(cycle) else drawConnectionScene(step, cycle)
            }
        }
    }
}

private fun DrawScope.drawBackdrop() {
    drawCircle(Mint.copy(alpha = 0.055f), radius = 95f, center = Offset(48f, 130f))
    drawCircle(Sky.copy(alpha = 0.055f), radius = 76f, center = Offset(272f, 74f))
    drawCircle(Amber.copy(alpha = 0.035f), radius = 62f, center = Offset(150f, 232f))
}

private fun cablePath(): Path = Path().apply {
    moveTo(262f, 223f)
    // Desce da porta do celular, faz a curva e sobe até a placa.
    cubicTo(262f, 250f, 195f, 245f, 165f, 205f)
    // Entra na horizontal na porta USB-C da ESP32-C3.
    cubicTo(150f, 188f, 160f, 126f, 133f, 126f)
}

private fun DrawScope.drawConnectionScene(step: Int, t: Float) {
    val plugProgress = if (step == 0) easeOutCubic((t / 0.52f).coerceIn(0f, 1f)) else 1f
    val connected = plugProgress >= 0.995f
    val ledOn = when {
        !connected -> false
        step == 3 -> ((t * 8f).toInt() % 2 == 0)
        else -> true
    }

    drawBoard(ledOn = ledOn)
    drawPhone(t = t, step = step, connected = connected)

    val path = cablePath()
    val measure = PathMeasure().apply { setPath(path, false) }
    val total = measure.length

    if (plugProgress > 0.002f) {
        val partial = Path()
        measure.getSegment(0f, total * plugProgress, partial, true)
        drawPath(partial, SceneCable, style = StrokeStyle(width = 5.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(
            partial,
            SceneCableShine.copy(alpha = 0.55f),
            style = StrokeStyle(width = 1.3f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    // Pacotes de energia percorrendo o cabo nos dois sentidos
    if (connected) {
        for (i in 0..2) {
            val raw = (t * 2.1f + i / 3f) % 1f
            val u = if (i % 2 == 0) raw else 1f - raw
            val pos = measure.getPosition(total * u)
            val color = if (i % 2 == 0) Mint else Sky
            drawCircle(color.copy(alpha = 0.22f), radius = 4.6f, center = pos)
            drawCircle(color, radius = 1.7f, center = pos)
        }
    }

    // Conector do cabo na ponta do caminho
    if (plugProgress > 0.01f) {
        val end = measure.getPosition(total * plugProgress)
        val tangent = measure.getTangent(total * plugProgress)
        val angle = Math.toDegrees(atan2(tangent.y.toDouble(), tangent.x.toDouble())).toFloat()
        rotate(degrees = angle, pivot = end) {
            drawRoundRect(
                color = Color(0xFF24312D),
                topLeft = Offset(end.x - 11f, end.y - 5.2f),
                size = Size(15f, 10.4f),
                cornerRadius = CornerRadius(3f, 3f),
            )
            drawRoundRect(
                color = Color(0xFF5A7169),
                topLeft = Offset(end.x - 11f, end.y - 5.2f),
                size = Size(15f, 10.4f),
                cornerRadius = CornerRadius(3f, 3f),
                style = StrokeStyle(width = 1f),
            )
            drawRoundRect(
                color = SceneMetalLight,
                topLeft = Offset(end.x + 4f, end.y - 3.2f),
                size = Size(6f, 6.4f),
                cornerRadius = CornerRadius(1.5f, 1.5f),
            )
            drawRoundRect(
                color = SceneMetalDark,
                topLeft = Offset(end.x + 4f, end.y - 3.2f),
                size = Size(6f, 6.4f),
                cornerRadius = CornerRadius(1.5f, 1.5f),
                style = StrokeStyle(width = 0.7f),
            )
        }
        if (connected) {
            val pulse = (t * 3f) % 1f
            drawCircle(
                color = Mint.copy(alpha = (1f - pulse) * 0.35f),
                radius = 7f + pulse * 12f,
                center = Offset(133f, 126f),
                style = StrokeStyle(width = 1.4f),
            )
        }
    }

    // Etiqueta do passo
    when (step) {
        0 -> drawChip("Cabo USB-C de dados + OTG", 12f, 8f, Color(0xFF0E2C24), TextPrimary, dot = Mint)
        1 -> drawChip("USB Serial/JTAG nativo — sem driver", 12f, 8f, Color(0xFF0F2A3D), Color(0xFFD6EDFF), dot = Sky)
        2 -> drawChip("Toque em Permitir", 12f, 8f, Color(0xFF382C12), Color(0xFFFFE3A6), dot = Amber)
        3 -> drawChip("Toque em Conectar no app", 12f, 8f, Color(0xFF0E2C24), TextPrimary, dot = Mint)
    }
}

private fun DrawScope.drawBoard(ledOn: Boolean) {
    // Sombra
    drawRoundRect(Color.Black.copy(alpha = 0.32f), Offset(17f, 94f), Size(102f, 74f), CornerRadius(7f, 7f))

    // Pinos dourados (castelos) nas duas bordas
    for (i in 0 until 9) {
        val x = 24f + i * 10f
        drawRoundRect(SceneGold, Offset(x, 86f), Size(4.6f, 6.4f), CornerRadius(1.2f, 1.2f))
        drawRoundRect(SceneGold, Offset(x, 166f), Size(4.6f, 6.4f), CornerRadius(1.2f, 1.2f))
    }

    // PCB
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF2C245C), Color(0xFF1A163C)),
            start = Offset(16f, 92f),
            end = Offset(118f, 166f),
        ),
        topLeft = Offset(16f, 92f),
        size = Size(102f, 74f),
        cornerRadius = CornerRadius(6f, 6f),
    )
    drawRoundRect(
        ScenePcbEdge.copy(alpha = 0.85f),
        Offset(16f, 92f),
        Size(102f, 74f),
        CornerRadius(6f, 6f),
        style = StrokeStyle(1.4f),
    )

    // Trilhas da antena
    for (i in 0 until 3) {
        drawLine(
            SceneGold.copy(alpha = 0.32f),
            Offset(22f, 121f + i * 5f),
            Offset(31f, 121f + i * 5f),
            strokeWidth = 1f,
        )
    }

    // Botões físicos BOOT e RESET
    drawRoundRect(SceneMetalLight, Offset(21f, 102f), Size(11f, 8f), CornerRadius(2f, 2f))
    drawRoundRect(SceneMetalDark, Offset(21f, 102f), Size(11f, 8f), CornerRadius(2f, 2f), style = StrokeStyle(0.8f))
    drawRoundRect(SceneMetalLight, Offset(21f, 138f), Size(11f, 8f), CornerRadius(2f, 2f))
    drawRoundRect(SceneMetalDark, Offset(21f, 138f), Size(11f, 8f), CornerRadius(2f, 2f), style = StrokeStyle(0.8f))

    // Blindagem metálica
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFFE1E9E6), Color(0xFFB7C5C1)),
            start = Offset(38f, 100f),
            end = Offset(98f, 150f),
        ),
        topLeft = Offset(38f, 100f),
        size = Size(60f, 50f),
        cornerRadius = CornerRadius(5f, 5f),
    )
    drawRoundRect(Color(0xFF6F807B), Offset(38f, 100f), Size(60f, 50f), CornerRadius(5f, 5f), style = StrokeStyle(1f))
    drawLabel("ESP32-C3", 68f, 123f, Color(0xFF1B2825), size = 8f, bold = true, align = Paint.Align.CENTER)
    drawLabel("Super Mini", 68f, 134f, Color(0xFF435651), size = 5.6f, align = Paint.Align.CENTER)
    drawLine(Color(0xFF8C9C98), Offset(48f, 140f), Offset(88f, 140f), strokeWidth = 0.8f)

    // LED onboard
    if (ledOn) drawCircle(Mint.copy(alpha = 0.28f), radius = 6.5f, center = Offset(109f, 101f))
    drawCircle(if (ledOn) Mint else Color(0xFF3B4C46), radius = 2.3f, center = Offset(109f, 101f))

    // Conector USB-C
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(SceneMetalLight, SceneMetalDark)),
        topLeft = Offset(118f, 114f),
        size = Size(14f, 24f),
        cornerRadius = CornerRadius(3f, 3f),
    )
    drawRoundRect(
        Color(0xFF5C6C67),
        Offset(118f, 114f),
        Size(14f, 24f),
        CornerRadius(3f, 3f),
        style = StrokeStyle(1f),
    )
    drawRoundRect(Color(0xFF17221F), Offset(126f, 120f), Size(5.5f, 12f), CornerRadius(1.6f, 1.6f))

    drawLabel("ESP32-C3 Super Mini", 16f, 80f, TextPrimary, size = 8.4f, bold = true)
}

private fun DrawScope.drawPhone(t: Float, step: Int, connected: Boolean) {
    // Sombra e corpo
    drawRoundRect(Color.Black.copy(alpha = 0.32f), Offset(222f, 40f), Size(86f, 188f), CornerRadius(16f, 16f))
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF1A2622), Color(0xFF0B1311)),
            start = Offset(220f, 36f),
            end = Offset(304f, 220f),
        ),
        topLeft = Offset(220f, 36f),
        size = Size(84f, 184f),
        cornerRadius = CornerRadius(15f, 15f),
    )
    drawRoundRect(
        Color(0xFF3B544C),
        Offset(220f, 36f),
        Size(84f, 184f),
        CornerRadius(15f, 15f),
        style = StrokeStyle(1.8f),
    )
    drawRoundRect(Color(0xFF344A43), Offset(304f, 78f), Size(2f, 22f), CornerRadius(1f, 1f))

    // Tela
    drawRoundRect(SceneScreen, Offset(225f, 42f), Size(74f, 172f), CornerRadius(10f, 10f))
    drawRoundRect(
        Color(0xFF1E3831),
        Offset(225f, 42f),
        Size(74f, 172f),
        CornerRadius(10f, 10f),
        style = StrokeStyle(1f),
    )
    drawRoundRect(Color(0xFF050B09), Offset(254f, 45f), Size(16f, 4f), CornerRadius(2f, 2f))

    // Porta USB-C do celular
    drawRoundRect(Color(0xFF1B2824), Offset(250f, 219f), Size(24f, 6f), CornerRadius(3f, 3f))
    drawRoundRect(
        Color(0xFF4E665E),
        Offset(250f, 219f),
        Size(24f, 6f),
        CornerRadius(3f, 3f),
        style = StrokeStyle(0.8f),
    )
    drawRoundRect(Mint.copy(alpha = 0.55f), Offset(256f, 221.4f), Size(12f, 1.2f), CornerRadius(0.6f, 0.6f))

    // Conteúdo da tela
    clipRect(left = 225f, top = 42f, right = 299f, bottom = 214f) {
        drawLabel("MicroLab ESP", 231f, 57f, Mint, size = 6.4f, bold = true)
        val dot = when {
            step == 2 -> Amber
            connected -> Mint
            else -> TextMuted
        }
        drawCircle(dot, radius = 1.9f, center = Offset(292f, 54.5f))
        drawLine(Color(0xFF1B332D), Offset(231f, 62f), Offset(293f, 62f), strokeWidth = 0.8f)

        when (step) {
            0 -> if (connected) drawScreenDetected(t) else drawScreenWaiting(t)
            1 -> drawScreenDetected(t)
            2 -> drawScreenPermission(t)
            3 -> drawScreenApp(t)
        }
    }

    // Reflexo sutil
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.05f), Color.Transparent),
            start = Offset(225f, 42f),
            end = Offset(299f, 160f),
        ),
        topLeft = Offset(225f, 42f),
        size = Size(74f, 172f),
        cornerRadius = CornerRadius(10f, 10f),
    )
}

private fun DrawScope.drawScreenWaiting(t: Float) {
    val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat())
    drawRoundRect(Mint.copy(alpha = 0.12f + 0.08f * pulse), Offset(250f, 80f), Size(24f, 11f), CornerRadius(4f, 4f))
    drawRoundRect(Mint.copy(alpha = 0.75f), Offset(256f, 84f), Size(12f, 3f), CornerRadius(1.5f, 1.5f))
    drawLabel("Aguardando", 262f, 113f, TextPrimary, size = 7.6f, bold = true, align = Paint.Align.CENTER)
    drawLabel("conexão USB", 262f, 123f, TextSecondary, size = 6.2f, align = Paint.Align.CENTER)
    for (i in 0 until 3) {
        val phase = t * 3f - i * 0.33f
        val alpha = (sin(phase * 2f * PI.toFloat()) * 0.5f + 0.5f).coerceIn(0.2f, 1f)
        drawCircle(Mint.copy(alpha = alpha), radius = 2.2f, center = Offset(252f + i * 10f, 137f))
    }
    drawLabel("Conecte o cabo", 262f, 198f, TextMuted, size = 5.8f, align = Paint.Align.CENTER)
}

private fun DrawScope.drawScreenDetected(t: Float) {
    val pulse = 0.5f + 0.5f * sin(t * 4f * PI.toFloat())
    drawCircle(Mint.copy(alpha = 0.16f + 0.10f * pulse), radius = 18f, center = Offset(262f, 94f))
    drawCircle(MintDeep, radius = 15f, center = Offset(262f, 94f))
    drawPath(
        checkPath(262f, 94f, 5.5f),
        Mint,
        style = StrokeStyle(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawLabel("Dispositivo USB", 262f, 127f, TextPrimary, size = 6.8f, bold = true, align = Paint.Align.CENTER)
    drawLabel("detectado", 262f, 136f, TextSecondary, size = 6f, align = Paint.Align.CENTER)
    drawRoundRect(SkyDeep, Offset(237f, 147f), Size(50f, 13f), CornerRadius(6.5f, 6.5f))
    drawLabel("USB Serial/JTAG", 262f, 155.6f, Sky, size = 5.2f, bold = true, align = Paint.Align.CENTER)
    drawLabel("Aguardando permissão…", 262f, 194f, Amber, size = 5.6f, align = Paint.Align.CENTER)
}

private fun DrawScope.drawScreenPermission(t: Float) {
    val q = t
    if (q >= 0.86f) {
        drawCircle(MintDeep, radius = 15f, center = Offset(262f, 92f))
        drawPath(
            checkPath(262f, 92f, 5.5f),
            Mint,
            style = StrokeStyle(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLabel("Permissão", 262f, 127f, TextPrimary, size = 7f, bold = true, align = Paint.Align.CENTER)
        drawLabel("concedida!", 262f, 137f, Mint, size = 7f, bold = true, align = Paint.Align.CENTER)
        drawLabel("Agora é só conectar", 262f, 154f, TextSecondary, size = 5.6f, align = Paint.Align.CENTER)
        return
    }

    // Escurece a tela
    drawRect(Color.Black.copy(alpha = 0.5f), Offset(225f, 42f), Size(74f, 172f))

    val appear = (q / 0.10f).coerceIn(0f, 1f)
    val hide = ((q - 0.80f) / 0.06f).coerceIn(0f, 1f)
    val alpha = (appear * (1f - hide)).coerceIn(0f, 1f)
    if (alpha > 0.01f) {
        val slide = (1f - appear) * 14f - hide * 10f
        clipRect(left = 225f, top = 62f, right = 299f, bottom = 214f) {
            drawRoundRect(
                Color(0xFFF0F6F3).copy(alpha = alpha),
                Offset(230f, 88f + slide),
                Size(64f, 82f),
                CornerRadius(7f, 7f),
            )
            drawLabel(
                "Permitir acesso",
                262f,
                103f + slide,
                Color(0xFF14231F).copy(alpha = alpha),
                size = 6.3f,
                bold = true,
                align = Paint.Align.CENTER,
            )
            drawLabel(
                "USB?",
                262f,
                112f + slide,
                Color(0xFF14231F).copy(alpha = alpha),
                size = 6.3f,
                bold = true,
                align = Paint.Align.CENTER,
            )
            drawLabel(
                "MicroLab ESP",
                262f,
                125f + slide,
                Color(0xFF52645F).copy(alpha = alpha),
                size = 5.3f,
                align = Paint.Align.CENTER,
            )
            drawLine(
                Color(0xFFC9D6D1).copy(alpha = alpha),
                Offset(236f, 143f + slide),
                Offset(288f, 143f + slide),
                strokeWidth = 0.7f,
            )
            val pressed = q in 0.52f..0.64f
            if (pressed) {
                drawRoundRect(
                    Mint.copy(alpha = 0.30f * alpha),
                    Offset(264f, 147f + slide),
                    Size(30f, 20f),
                    CornerRadius(5f, 5f),
                )
            }
            drawLabel(
                "Cancelar",
                246f,
                159f + slide,
                Color(0xFF52645F).copy(alpha = alpha),
                size = 5.6f,
                bold = true,
                align = Paint.Align.CENTER,
            )
            drawLabel(
                "Permitir",
                279f,
                159f + slide,
                Color(0xFF0B7A55).copy(alpha = alpha),
                size = 5.6f,
                bold = true,
                align = Paint.Align.CENTER,
            )
        }

        // Indicador de toque em "Permitir" (logo abaixo do texto, para não cobri-lo)
        if (q in 0.46f..0.66f) {
            val progress = (q - 0.46f) / 0.20f
            val center = Offset(279f, 165f + slide)
            drawCircle(
                Mint.copy(alpha = (1f - progress) * 0.6f),
                radius = 4f + progress * 12f,
                center = center,
                style = StrokeStyle(width = 1.5f),
            )
            if (progress in 0.2f..0.82f) {
                drawCircle(Color(0xFFF2C9A5), radius = 4.7f, center = center)
                drawCircle(
                    Color.White.copy(alpha = 0.85f),
                    radius = 4.7f,
                    center = center,
                    style = StrokeStyle(width = 1f),
                )
            }
        }
    }
    drawLabel("Toque em Permitir", 262f, 198f, Amber, size = 5.8f, bold = true, align = Paint.Align.CENTER)
}

private fun DrawScope.drawScreenApp(t: Float) {
    val connected = t >= 0.60f

    // Cartão da placa
    drawRoundRect(Surface1, Offset(229f, 72f), Size(66f, 42f), CornerRadius(7f, 7f))
    drawRoundRect(
        if (connected) Mint.copy(alpha = 0.5f) else Stroke,
        Offset(229f, 72f),
        Size(66f, 42f),
        CornerRadius(7f, 7f),
        style = StrokeStyle(0.9f),
    )
    drawRoundRect(Color(0xFF2A2258), Offset(235f, 82f), Size(16f, 11f), CornerRadius(2f, 2f))
    drawRoundRect(SceneMetalLight, Offset(238f, 84.5f), Size(10f, 6f), CornerRadius(1.5f, 1.5f))
    drawRoundRect(SceneGold, Offset(248f, 85.5f), Size(3.5f, 4f), CornerRadius(1f, 1f))
    drawLabel("ESP32-C3", 256f, 89f, TextPrimary, size = 6.2f, bold = true)
    drawLabel(
        if (connected) "MicroPython" else "USB Serial/JTAG",
        256f,
        98f,
        if (connected) Mint else TextSecondary,
        size = 4.8f,
    )

    // Botão Conectar
    if (!connected) {
        val pressed = t in 0.50f..0.60f
        val glow = 0.5f + 0.5f * sin(t * 8f * PI.toFloat())
        drawRoundRect(
            Mint.copy(alpha = 0.18f + 0.14f * glow),
            Offset(232f, 124f),
            Size(60f, 22f),
            CornerRadius(7f, 7f),
            style = StrokeStyle(1.2f),
        )
        drawRoundRect(
            if (pressed) Color(0xFF2BB58B) else Mint,
            Offset(235f, 127f),
            Size(54f, 16f),
            CornerRadius(5f, 5f),
        )
        drawLabel("Conectar", 262f, 138f, Color(0xFF04241A), size = 6.3f, bold = true, align = Paint.Align.CENTER)
    } else {
        drawRoundRect(MintDeep, Offset(235f, 127f), Size(54f, 16f), CornerRadius(5f, 5f))
        drawRoundRect(
            Mint.copy(alpha = 0.6f),
            Offset(235f, 127f),
            Size(54f, 16f),
            CornerRadius(5f, 5f),
            style = StrokeStyle(0.8f),
        )
        drawLabel("MicroPython pronto", 262f, 137.4f, Mint, size = 5.2f, bold = true, align = Paint.Align.CENTER)
    }

    // Linhas de conteúdo
    drawRoundRect(Surface2, Offset(233f, 157f), Size(44f, 7f), CornerRadius(3.5f, 3.5f))
    drawRoundRect(Surface2, Offset(233f, 168f), Size(56f, 7f), CornerRadius(3.5f, 3.5f))

    if (connected) {
        drawCircle(MintDeep, radius = 9f, center = Offset(262f, 190f))
        drawPath(
            checkPath(262f, 190f, 3.4f),
            Mint,
            style = StrokeStyle(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawLabel("Pronto para programar", 262f, 207f, Mint, size = 5.2f, bold = true, align = Paint.Align.CENTER)
    } else {
        drawLabel("Aguardando você tocar…", 262f, 201f, TextMuted, size = 5.4f, align = Paint.Align.CENTER)
    }

    // Indicador de toque no botão Conectar
    if (t in 0.44f..0.64f) {
        val progress = (t - 0.44f) / 0.20f
        val center = Offset(262f, 135f)
        drawCircle(
            Mint.copy(alpha = (1f - progress) * 0.6f),
            radius = 4f + progress * 12f,
            center = center,
            style = StrokeStyle(width = 1.5f),
        )
        if (progress in 0.2f..0.82f) {
            drawCircle(Color(0xFFF2C9A5), radius = 4.7f, center = center)
            drawCircle(
                Color.White.copy(alpha = 0.85f),
                radius = 4.7f,
                center = center,
                style = StrokeStyle(width = 1f),
            )
        }
    }
}

private fun DrawScope.drawBootloaderScene(t: Float) {
    val q = t
    val holdBoot = q < 0.34f
    val pressReset = q in 0.42f..0.60f
    val releaseBoot = q in 0.72f..0.90f
    val bootPressed = holdBoot || releaseBoot
    val activeStep = when {
        q < 0.36f -> 0
        q < 0.68f -> 1
        q < 0.92f -> 2
        else -> -1
    }

    drawChip(
        "Modo bootloader manual (opcional)",
        10f,
        8f,
        Color(0xFF382C12),
        Color(0xFFFFE3A6),
        dot = Amber,
        size = 9.6f,
    )

    // Sombra
    drawRoundRect(Color.Black.copy(alpha = 0.32f), Offset(51f, 62f), Size(224f, 130f), CornerRadius(13f, 13f))

    // Pinos
    for (i in 0 until 16) {
        val x = 62f + i * 12.8f
        drawRoundRect(SceneGold, Offset(x, 50f), Size(6f, 8f), CornerRadius(1.6f, 1.6f))
        drawRoundRect(SceneGold, Offset(x, 188f), Size(6f, 8f), CornerRadius(1.6f, 1.6f))
    }

    // PCB ampliada
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF2B235C), Color(0xFF191538)),
            start = Offset(48f, 58f),
            end = Offset(272f, 188f),
        ),
        topLeft = Offset(48f, 58f),
        size = Size(224f, 130f),
        cornerRadius = CornerRadius(12f, 12f),
    )
    drawRoundRect(
        ScenePcbEdge.copy(alpha = 0.9f),
        Offset(48f, 58f),
        Size(224f, 130f),
        CornerRadius(12f, 12f),
        style = StrokeStyle(2f),
    )

    for (i in 0 until 4) {
        drawLine(
            SceneGold.copy(alpha = 0.28f),
            Offset(54f, 173f + i * 3f),
            Offset(80f, 173f + i * 3f),
            strokeWidth = 1.2f,
        )
    }

    // Blindagem
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFFE5ECEA), Color(0xFFB4C2BE)),
            start = Offset(108f, 78f),
            end = Offset(232f, 168f),
        ),
        topLeft = Offset(108f, 78f),
        size = Size(124f, 90f),
        cornerRadius = CornerRadius(10f, 10f),
    )
    drawRoundRect(Color(0xFF687A75), Offset(108f, 78f), Size(124f, 90f), CornerRadius(10f, 10f), style = StrokeStyle(1.4f))
    drawLabel("ESP32-C3", 170f, 118f, Color(0xFF192622), size = 17f, bold = true, align = Paint.Align.CENTER)
    drawLabel("Super Mini", 170f, 134f, Color(0xFF3F524D), size = 9f, align = Paint.Align.CENTER)
    drawLine(Color(0xFF8FA09B), Offset(126f, 144f), Offset(214f, 144f), strokeWidth = 1.2f)
    drawLabel("USB Serial/JTAG", 170f, 157f, Color(0xFF5D6F6A), size = 7f, align = Paint.Align.CENTER)

    // LED
    drawCircle(Amber.copy(alpha = 0.3f), radius = 9f, center = Offset(252f, 70f))
    drawCircle(Amber, radius = 3.4f, center = Offset(252f, 70f))

    // Botões físicos
    drawButton(62f, 84f, 36f, 24f, "BOOT", bootPressed, SceneMetalLight, Amber)
    drawButton(62f, 132f, 36f, 24f, "RESET", pressReset, SceneMetalLight, Color(0xFFFF8F8F))

    // Indicador de toque (na borda inferior dos botões, sem cobrir os rótulos)
    val bootTouch = Offset(80f, 110f)
    val resetTouch = Offset(80f, 158f)
    val touchPos: Offset?
    var touchAlpha = 1f
    when {
        q < 0.30f -> touchPos = bootTouch
        q < 0.42f -> {
            val k = smooth((q - 0.30f) / 0.12f)
            touchPos = Offset(lerp(bootTouch.x, resetTouch.x, k), lerp(bootTouch.y, resetTouch.y, k))
        }
        q < 0.60f -> touchPos = resetTouch
        q < 0.72f -> {
            val k = smooth((q - 0.60f) / 0.12f)
            touchPos = Offset(lerp(resetTouch.x, bootTouch.x, k), lerp(resetTouch.y, bootTouch.y, k))
        }
        q < 0.88f -> touchPos = bootTouch
        else -> {
            touchPos = null
            touchAlpha = 0f
        }
    }
    if (touchPos != null) {
        if (q < 0.30f) {
            val progress = q / 0.30f
            drawCircle(
                Amber.copy(alpha = (1f - progress) * 0.65f),
                radius = 8f + progress * 15f,
                center = bootTouch,
                style = StrokeStyle(width = 2f),
            )
        }
        if (q in 0.42f..0.60f) {
            val progress = (q - 0.42f) / 0.18f
            drawCircle(
                Amber.copy(alpha = (1f - progress) * 0.7f),
                radius = 6f + progress * 17f,
                center = resetTouch,
                style = StrokeStyle(width = 2f),
            )
        }
        drawCircle(Color(0xFFF2C9A5).copy(alpha = touchAlpha), radius = 8f, center = touchPos)
        drawCircle(
            Color.White.copy(alpha = 0.85f * touchAlpha),
            radius = 8f,
            center = touchPos,
            style = StrokeStyle(width = 1.6f),
        )
        drawCircle(Color(0xFFD9A77C).copy(alpha = touchAlpha), radius = 3.2f, center = touchPos)
    }

    // Chips de instrução na base
    val labels = listOf("1  Segure BOOT", "2  Toque RESET", "3  Solte BOOT")
    var x = 12f
    labels.forEachIndexed { index, label ->
        val active = index == activeStep
        val paint = textPaint(if (active) Color(0xFFFFE3A6) else TextMuted, 9.2f, bold = true)
        val width = paint.measureText(label) + 24f
        drawRoundRect(
            if (active) Color(0xFF5A4315) else Color(0xFF10211C),
            Offset(x, 220f),
            Size(width, 22f),
            CornerRadius(11f, 11f),
        )
        drawRoundRect(
            (if (active) Amber else Stroke).copy(alpha = if (active) 0.85f else 0.7f),
            Offset(x, 220f),
            Size(width, 22f),
            CornerRadius(11f, 11f),
            style = StrokeStyle(if (active) 1.2f else 0.8f),
        )
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawText(label, x + 12f, 220f + 14.8f, paint)
        }
        x += width + 7f
    }
}

private fun DrawScope.drawButton(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    label: String,
    pressed: Boolean,
    base: Color,
    pressedColor: Color,
) {
    if (pressed) {
        drawRoundRect(pressedColor.copy(alpha = 0.35f), Offset(x - 4f, y - 4f), Size(w + 8f, h + 8f), CornerRadius(8f, 8f))
    }
    drawRoundRect(if (pressed) pressedColor else base, Offset(x, y), Size(w, h), CornerRadius(5f, 5f))
    drawRoundRect(Color(0xFF3A4A45), Offset(x, y), Size(w, h), CornerRadius(5f, 5f), style = StrokeStyle(1.2f))
    drawLabel(label, x + w / 2f, y + h / 2f + 2.8f, Color(0xFF16231F), size = 7.4f, bold = true, align = Paint.Align.CENTER)
}

// ------------------------------------------------------------------ Helpers de desenho

private fun DrawScope.textPaint(color: Color, size: Float, bold: Boolean = false): Paint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

private fun DrawScope.drawLabel(
    text: String,
    x: Float,
    y: Float,
    color: Color,
    size: Float = 9f,
    bold: Boolean = false,
    align: Paint.Align = Paint.Align.LEFT,
) {
    val paint = textPaint(color, size, bold).apply { textAlign = align }
    drawIntoCanvas { canvas -> canvas.nativeCanvas.drawText(text, x, y, paint) }
}

private fun DrawScope.drawChip(
    text: String,
    x: Float,
    y: Float,
    bg: Color,
    fg: Color,
    dot: Color? = null,
    size: Float = 10f,
) {
    val paint = textPaint(fg, size, bold = true)
    val dotWidth = if (dot != null) 9f else 0f
    val width = paint.measureText(text) + 18f + dotWidth
    val height = 22f
    drawRoundRect(bg, Offset(x, y), Size(width, height), CornerRadius(11f, 11f))
    drawRoundRect(
        fg.copy(alpha = 0.25f),
        Offset(x, y),
        Size(width, height),
        CornerRadius(11f, 11f),
        style = StrokeStyle(0.8f),
    )
    if (dot != null) {
        drawCircle(dot, radius = 2.6f, center = Offset(x + 11f, y + height / 2f))
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.drawText(text, x + 9f + dotWidth, y + height / 2f + size * 0.36f, paint)
    }
}

private fun checkPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx - r * 0.58f, cy + r * 0.02f)
    lineTo(cx - r * 0.10f, cy + r * 0.48f)
    lineTo(cx + r * 0.64f, cy - r * 0.44f)
}

private fun easeOutCubic(value: Float): Float {
    val inv = 1f - value
    return 1f - inv * inv * inv
}

private fun smooth(value: Float): Float = value * value * (3f - 2f * value)

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
