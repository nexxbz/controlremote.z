package com.example.remoto

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import androidx.compose.runtime.rememberUpdatedState

/** Teclas del control. Se envían por wifi como texto con su nombre (por ejemplo "K:VOL_UP"). */
enum class Key {
    UP, DOWN, LEFT, RIGHT, OK,
    HOME, BACK, MENU, GUIDE, POWER, SETTINGS,
    VOL_UP, VOL_DOWN, MUTE, CAPTIONS,
    BRIGHT_UP, BRIGHT_DOWN,
    REWIND, PLAY, PAUSE, PLAY_PAUSE, FORWARD, STOP, PREV, NEXT, REPEAT, SCREENSHOT,
    RED, GREEN, BLUE, YELLOW,
    SPACE, BACKSPACE, ENTER,
    N0, N1, N2, N3, N4, N5, N6, N7, N8, N9
}

interface RemoteController {
    fun send(key: Key)
    fun sendText(text: String)
    fun moveMouse(dx: Int, dy: Int)
    fun click(right: Boolean)
    fun scroll(amount: Int)
    fun drag(start: Boolean)
}

// Colores inspirados en el control físico de Google TV (blanco mate + acentos)
internal val Bg = Color(0xFF0A0A0C)
internal val RemoteBody = Color(0xFFF2F2F5)          // cuerpo del mando (blanco)
internal val Btn = Color(0xFFE8E8EC)                 // botones
internal val BtnDark = Color(0xFF2A2A30)             // botones oscuros (Netflix etc)
internal val Ico = Color(0xFF1A1A1E)                 // iconos sobre blanco
internal val IcoLight = Color(0xFFE4E4EA)            // iconos sobre oscuro
internal val Accent = Color(0xFF1E88E5)

/**
 * Control remoto rediseñado para parecerse al Google TV Streamer Remote.
 * Mantiene todas las funciones originales + soporte mejorado para scrcpy --new-display.
 */
@Composable
fun RemoteScreen(
    deviceName: String,
    status: String,
    controller: RemoteController,
    settings: AppSettings,
    displayCount: Int = 1,
    activeDisplayIndex: Int = 0,
    secondaryOverlayBlocked: Boolean = false,
    displayNote: String = "",
    inputWarning: String = "",
    onSelectDisplay: (Int, Boolean) -> Unit = { _, _ -> },
    onHideMouse: () -> Unit = {},
    onKeyboard: () -> Unit,
    onBluetooth: () -> Unit,
    onDevices: () -> Unit,
    onDisconnect: () -> Unit
) {
    var touchpad by remember { mutableStateOf(settings.touchpadDefault) }
    var showNumbers by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val maxW = maxWidth
        val maxH = maxHeight

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── Header ───────────────────────────────────────────────
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        deviceName,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    if (status.isNotEmpty()) {
                        Text(status, color = Color.Gray, fontSize = 12.sp, maxLines = 2)
                    }
                }
                // Toggle touchpad / D-pad
                IconButton(onClick = {
                    val next = !touchpad
                    touchpad = next
                    if (next) onSelectDisplay(activeDisplayIndex, true) else onHideMouse()
                }) {
                    Icon(
                        if (touchpad) Icons.Filled.OpenWith else Icons.Filled.Mouse,
                        contentDescription = "Cambiar a ${if (touchpad) "cruceta" else "panel táctil"}",
                        tint = IcoLight,
                        modifier = Modifier.size(26.dp)
                    )
                }
                IconButton(onClick = onKeyboard) {
                    Icon(Icons.Filled.Keyboard, null, tint = IcoLight, modifier = Modifier.size(26.dp))
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, null, tint = IcoLight, modifier = Modifier.size(26.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (settings.btMode) {
                            DropdownMenuItem(
                                text = { Text("Ratón y teclas por Bluetooth") },
                                onClick = { menu = false; onBluetooth() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Dispositivos") },
                            onClick = { menu = false; onDevices() }
                        )
                        DropdownMenuItem(
                            text = { Text("Desconectar") },
                            onClick = { menu = false; onDisconnect() }
                        )
                    }
                }
            }

            // ── Selector de pantallas (scrcpy --new-display) ──────────
            if (displayCount > 1 || secondaryOverlayBlocked || displayNote.isNotEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (i in 0 until maxOf(displayCount, 1)) {
                            val selected = i == activeDisplayIndex
                            val label = when (i) {
                                0 -> "Teléfono"
                                1 -> "Scrcpy / TV"
                                else -> "Pantalla ${i + 1}"
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) Accent else Color(0xFF1C1C22))
                                    .clickable { onSelectDisplay(i, touchpad) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (selected) Color.White else IcoLight,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    when {
                        secondaryOverlayBlocked -> {
                            Text(
                                "Para ver el puntero en scrcpy activa \"Mostrar sobre otras apps\" en el teléfono receptor.",
                                color = Color(0xFFF5C451),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                        }
                        displayNote.isNotEmpty() -> {
                            Text(displayNote, color = Color(0xFFA0A8B8), fontSize = 12.sp, textAlign = TextAlign.Center)
                        }
                        displayCount <= 1 -> {
                            Text(
                                "Abre scrcpy --new-display para controlar la segunda pantalla",
                                color = Color.Gray,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            val note = if (activeDisplayIndex > 0)
                                "Controlando Pantalla ${activeDisplayIndex + 1} (scrcpy)"
                            else
                                "Controlando el teléfono · Toca \"Scrcpy / TV\" para la segunda pantalla"
                            Text(note, color = Color(0xFFA0A8B8), fontSize = 12.sp, textAlign = TextAlign.Center)
                        }
                    }

                    if (inputWarning.isNotEmpty()) {
                        Text(inputWarning, color = Color(0xFFF5C451), fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                }
            }

            // ── Cuerpo del mando (estilo Google TV) ───────────────────
            val remoteWidth = min(maxW.value * 0.92f, 340f).dp
            val remoteShape = RoundedCornerShape(40.dp)

            Box(
                Modifier
                    .width(remoteWidth)
                    .shadow(16.dp, remoteShape)
                    .clip(remoteShape)
                    .background(RemoteBody)
                    .padding(horizontal = 18.dp, vertical = 22.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // ── D-pad grande ──────────────────────────────────
                    if (touchpad) {
                        // Panel táctil dentro del cuerpo del mando
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color(0xFFD8D8DE))
                        ) {
                            TouchpadArea(
                                controller,
                                settings,
                                Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        GoogleStyleDPad(
                            size = min(remoteWidth.value * 0.72f, 210f).dp,
                            controller = controller
                        )
                    }

                    // ── Dos columnas de botones (layout Google TV) ────
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        // Columna izquierda
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            RoundBtn(Icons.AutoMirrored.Filled.ArrowBack, "Atrás") {
                                controller.send(Key.BACK)
                            }
                            RoundBtn(Icons.Filled.Mic, "Asistente") {
                                // Envío de voz / menú de voz (puede mapearse a MENU o a una acción especial)
                                controller.send(Key.MENU)
                            }
                            RoundBtn(Icons.Filled.VolumeOff, "Mute") {
                                controller.send(Key.MUTE)
                            }
                            RoundBtnText("YouTube", dark = false) {
                                // Atajo personalizable – por ahora abre YouTube vía texto o se puede mapear
                                controller.sendText("youtube")
                            }
                        }

                        // Columna derecha
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            RoundBtn(Icons.Filled.Home, "Inicio") {
                                controller.send(Key.HOME)
                            }
                            // Volumen largo (estilo Google)
                            VolumePill(
                                onUp = { controller.send(Key.VOL_UP) },
                                onDown = { controller.send(Key.VOL_DOWN) }
                            )
                            RoundBtnText("NETFLIX", dark = true) {
                                controller.sendText("netflix")
                            }
                        }
                    }

                    // ── Fila inferior: Power + Estrella (personalizable) ─
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RoundBtn(Icons.Filled.PowerSettingsNew, "Power") {
                            controller.send(Key.POWER)
                        }
                        // Estrella = más opciones / personalizable
                        RoundBtn(Icons.Filled.Star, "Más") {
                            showMore = true
                        }
                    }

                    // ── Media + extras (debajo, más compactos) ─────────
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SmallRound(Icons.Filled.Replay) { controller.send(Key.REWIND) }
                        SmallRound(Icons.Filled.PlayArrow) { controller.send(Key.PLAY_PAUSE) }
                        SmallRound(Icons.Filled.FastForward) { controller.send(Key.FORWARD) }
                        SmallRound(Icons.Filled.Dialpad) { showNumbers = true }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showNumbers) NumberPadDialog(controller) { showNumbers = false }
    if (showMore) MoreButtonsDialog(controller) { showMore = false }
}

// ─────────────────────────────────────────────────────────────────────
// Componentes visuales estilo Google TV
// ─────────────────────────────────────────────────────────────────────

@Composable
private fun GoogleStyleDPad(size: Dp, controller: RemoteController) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFFE0E0E6))
            .border(1.dp, Color(0xFFC8C8D0), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        // Flechas
        ArrowBtn(
            Modifier.align(Alignment.TopCenter).padding(top = size * 0.06f),
            size,
            Icons.Filled.KeyboardArrowUp
        ) { controller.send(Key.UP) }

        ArrowBtn(
            Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.06f),
            size,
            Icons.Filled.KeyboardArrowDown
        ) { controller.send(Key.DOWN) }

        ArrowBtn(
            Modifier.align(Alignment.CenterStart).padding(start = size * 0.06f),
            size,
            Icons.Filled.KeyboardArrowLeft
        ) { controller.send(Key.LEFT) }

        ArrowBtn(
            Modifier.align(Alignment.CenterEnd).padding(end = size * 0.06f),
            size,
            Icons.Filled.KeyboardArrowRight
        ) { controller.send(Key.RIGHT) }

        // Botón central OK
        Box(
            Modifier
                .align(Alignment.Center)
                .size(size * 0.32f)
                .clip(CircleShape)
                .background(Color(0xFFCFCFD6))
                .clickable { controller.send(Key.OK) },
            contentAlignment = Alignment.Center
        ) {
            // Pequeño círculo interior
            Box(
                Modifier
                    .size(size * 0.18f)
                    .clip(CircleShape)
                    .background(Color(0xFFB8B8C0))
            )
        }
    }
}

@Composable
private fun ArrowBtn(
    modifier: Modifier,
    size: Dp,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val interaction = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val scope = rememberCoroutineScope()

    Box(
        modifier
            .size(size * 0.26f)
            .clip(CircleShape)
            .indication(interaction, indication)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val press = PressInteraction.Press(down.position)
                    interaction.tryEmit(press)
                    currentOnClick()
                    val job = scope.launch {
                        delay(420L)
                        while (true) {
                            currentOnClick()
                            delay(90L)
                        }
                    }
                    waitForUpOrCancellation()
                    job.cancel()
                    interaction.tryEmit(PressInteraction.Release(press))
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Ico, modifier = Modifier.size(size * 0.14f))
    }
}

@Composable
private fun RoundBtn(icon: ImageVector, contentDesc: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Btn)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDesc, tint = Ico, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun RoundBtnText(label: String, dark: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (dark) BtnDark else Btn)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (dark) Color.White else Ico,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun VolumePill(onUp: () -> Unit, onDown: () -> Unit) {
    Column(
        Modifier
            .width(52.dp)
            .height(110.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Btn)
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(onClick = onUp),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Add, "Vol +", tint = Ico, modifier = Modifier.size(22.dp))
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(onClick = onDown),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Remove, "Vol -", tint = Ico, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun SmallRound(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Btn)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Ico, modifier = Modifier.size(20.dp))
    }
}

// ─────────────────────────────────────────────────────────────────────
// Helpers que ya existían (se mantienen)
// ─────────────────────────────────────────────────────────────────────

@Composable
private fun IconKey(icon: ImageVector, cell: Dp, onClick: () -> Unit) =
    Icon(icon, null, tint = Ico, modifier = Modifier.size(cell * 0.5f).clickable { onClick() })

@Composable
private fun Round(size: Dp, icon: ImageVector, onClick: () -> Unit) =
    Box(
        Modifier.size(size).clip(CircleShape).background(Btn).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Ico, modifier = Modifier.size(size * 0.45f)) }

@Composable
private fun Pill(width: Dp, height: Dp, top: ImageVector, bottom: ImageVector, onTop: () -> Unit, onBottom: () -> Unit) =
    Column(Modifier.size(width, height).clip(RoundedCornerShape(50)).background(Btn)) {
        Box(Modifier.weight(1f).fillMaxWidth().clickable { onTop() }, contentAlignment = Alignment.Center) {
            Icon(top, null, tint = Ico, modifier = Modifier.size(width * 0.45f))
        }
        Box(Modifier.weight(1f).fillMaxWidth().clickable { onBottom() }, contentAlignment = Alignment.Center) {
            Icon(bottom, null, tint = Ico, modifier = Modifier.size(width * 0.45f))
        }
    }

/** Píldora de reproducción con los íconos redondeados del control original. */
@Composable
private fun MediaPill(width: Dp, height: Dp, controller: RemoteController) {
    Box(Modifier.width(width).height(height).clip(RoundedCornerShape(50)).background(Btn)) {
        Canvas(Modifier.matchParentSize()) {
            val u = size.height / 223f
            val cx = size.width / 2f
            val cy = size.height / 2f
            drawSkip(Offset(size.width * 0.133f, cy), u, false)
            drawSkip(Offset(size.width * 0.864f, cy), u, true)

            // Play: triángulo con esquinas redondeadas
            val pc = Offset(cx - 61f * u, cy)
            roundedTriangle(
                Offset(pc.x - 28.5f * u, pc.y - 36f * u),
                Offset(pc.x - 28.5f * u, pc.y + 36f * u),
                Offset(pc.x + 28.5f * u, pc.y),
                7f * u, Ico
            )

            // Pausa: dos barras redondeadas
            val bc = Offset(cx + 56f * u, cy)
            drawRoundRect(Ico, Offset(bc.x - 33f * u, bc.y - 39f * u), Size(22f * u, 78f * u), CornerRadius(11f * u))
            drawRoundRect(Ico, Offset(bc.x + 11f * u, bc.y - 39f * u), Size(22f * u, 78f * u), CornerRadius(11f * u))
        }
        Row(Modifier.matchParentSize()) {
            Box(Modifier.weight(30f).fillMaxHeight().clickable { controller.send(Key.REWIND) })
            Box(Modifier.weight(40f).fillMaxHeight().clickable { controller.send(Key.PLAY_PAUSE) })
            Box(Modifier.weight(30f).fillMaxHeight().clickable { controller.send(Key.FORWARD) })
        }
    }
}

/** Retroceder / adelantar: dos triángulos redondeados juntos. */
private fun DrawScope.drawSkip(center: Offset, u: Float, forward: Boolean) {
    val dir = if (forward) 1f else -1f
    val tips = if (forward) listOf(-2f, 46f) else listOf(-47f, 3f)
    for (t in tips) {
        val tip = Offset(center.x + t * u, center.y)
        val baseX = tip.x - dir * 45f * u
        roundedTriangle(
            tip,
            Offset(baseX, center.y - 29f * u),
            Offset(baseX, center.y + 29f * u),
            5f * u, Ico
        )
    }
}

/** Triángulo con las esquinas redondeadas: se reduce hacia su centro y se rellena con un borde redondo. */
private fun DrawScope.roundedTriangle(a: Offset, b: Offset, c: Offset, r: Float, color: Color) {
    val la = (b - c).getDistance()
    val lb = (a - c).getDistance()
    val lc = (a - b).getDistance()
    val per = la + lb + lc
    val inc = Offset((la * a.x + lb * b.x + lc * c.x) / per, (la * a.y + lb * b.y + lc * c.y) / per)
    val area = abs((b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y)) / 2f
    val rho = 2f * area / per
    val k = ((rho - r) / rho).coerceIn(0.1f, 1f)
    fun sc(p: Offset) = Offset(inc.x + (p.x - inc.x) * k, inc.y + (p.y - inc.y) * k)
    val pa = sc(a)
    val pb = sc(b)
    val pc = sc(c)
    val path = Path()
    path.moveTo(pa.x, pa.y)
    path.lineTo(pb.x, pb.y)
    path.lineTo(pc.x, pc.y)
    path.close()
    drawPath(path, color)
    drawPath(path, color, style = Stroke(width = 2f * r, join = StrokeJoin.Round, cap = StrokeCap.Round))
}
