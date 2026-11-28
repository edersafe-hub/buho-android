package com.eder.buho.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

// ── Búho dibujado (cambia de expresión) ────────────────────────────
@Composable
fun Buho(expresion: String, modifier: Modifier = Modifier, cuerpo: Color = LocalPaleta.current.primario) {
    val acento = LocalPaleta.current.acento
    val gris = LocalPaleta.current.gris
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.38f
        val c = Offset(size.width / 2f, size.height * 0.56f)
        dibujarBuho(c, r, expresion, cuerpo, acento, gris)
    }
}

fun DrawScope.dibujarBuho(c: Offset, r: Float, expresion: String, cuerpo: Color, acento: Color, gris: Color) {
    val tinta = Color(0xFF1F2A37)
    for (lado in listOf(-1f, 1f)) {
        val oreja = Path().apply {
            moveTo(c.x + lado * r * .75f, c.y - r * .55f)
            lineTo(c.x + lado * r * .45f, c.y - r * 1.15f)
            lineTo(c.x + lado * r * .2f, c.y - r * .7f)
            close()
        }
        drawPath(oreja, cuerpo)
    }
    drawOval(cuerpo, topLeft = Offset(c.x - r, c.y - r * .8f), size = Size(2 * r, 1.8f * r))
    drawOval(lerp(cuerpo, Color.White, .75f), topLeft = Offset(c.x - r * .55f, c.y + r * .05f),
        size = Size(1.1f * r, .85f * r))
    val grosor = (r / 9f).coerceAtLeast(2f)
    for (lado in listOf(-1f, 1f)) {
        val ojo = Offset(c.x + lado * r * .38f, c.y - r * .18f)
        when (expresion) {
            "dormido", "parpadeo" -> drawLine(tinta, Offset(ojo.x - r * .25f, ojo.y), Offset(ojo.x + r * .25f, ojo.y),
                strokeWidth = grosor, cap = StrokeCap.Round)
            "feliz" -> drawArc(tinta, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(ojo.x - r * .25f, ojo.y - r * .15f), size = Size(r * .5f, r * .4f),
                style = Stroke(width = grosor, cap = StrokeCap.Round))
            else -> {
                val grande = if (expresion == "sorprendido") 1.2f else 1f
                drawCircle(Color.White, radius = r * .32f * grande, center = ojo)
                val pupila = r * (if (expresion == "sorprendido") .08f else .13f)
                val baja = if (expresion == "triste") r * .1f else 0f
                drawCircle(tinta, radius = pupila, center = Offset(ojo.x, ojo.y + baja))
                if (expresion == "triste") {
                    drawLine(tinta, Offset(ojo.x - lado * r * .3f, ojo.y - r * .42f),
                        Offset(ojo.x + lado * r * .1f, ojo.y - r * .32f), strokeWidth = grosor)
                }
            }
        }
    }
    if (expresion == "sorprendido") {
        drawOval(acento, topLeft = Offset(c.x - r * .1f, c.y + r * .1f), size = Size(r * .2f, r * .22f))
    } else {
        val pico = Path().apply {
            moveTo(c.x - r * .12f, c.y + r * .1f)
            lineTo(c.x + r * .12f, c.y + r * .1f)
            lineTo(c.x, c.y + r * .35f)
            close()
        }
        drawPath(pico, acento)
    }
    if (expresion == "dormido") {
        drawCircle(gris, radius = r * .07f, center = Offset(c.x + r * 1.05f, c.y - r * .75f))
        drawCircle(gris, radius = r * .05f, center = Offset(c.x + r * 1.3f, c.y - r * 1.05f))
    }
}

// ── Íconos del menú dibujados a mano ───────────────────────────────
@Composable
fun IconoMenu(nombre: String, color: Color, modifier: Modifier = Modifier.size(20.dp)) {
    Canvas(modifier = modifier) {
        val s = size.width / 18f
        val linea = Stroke(width = 2f * s, cap = StrokeCap.Round)
        fun o(x: Float, y: Float) = Offset(x * s, y * s)
        when (nombre) {
            "temas" -> {
                drawRect(color, topLeft = o(2f, 5f), size = Size(14f * s, 10f * s), style = linea)
                drawLine(color, o(2f, 3f), o(8f, 3f), strokeWidth = 2f * s)
            }
            "chat" -> {
                drawOval(color, topLeft = o(2f, 2f), size = Size(14f * s, 11f * s), style = linea)
                drawLine(color, o(5f, 12f), o(3f, 17f), strokeWidth = 2f * s)
            }
            "examen" -> {
                drawRect(color, topLeft = o(3f, 2f), size = Size(12f * s, 14f * s), style = linea)
                drawLine(color, o(5f, 7f), o(7f, 9f), strokeWidth = 2f * s)
                drawLine(color, o(7f, 9f), o(12f, 4f), strokeWidth = 2f * s)
                drawLine(color, o(6f, 13f), o(12f, 13f), strokeWidth = 2f * s)
            }
            "tarjetas" -> {
                drawRect(color, topLeft = o(5f, 2f), size = Size(11f * s, 10f * s), style = linea)
                drawRect(color, topLeft = o(2f, 6f), size = Size(11f * s, 10f * s), style = linea)
            }
            "reloj" -> {
                drawCircle(color, radius = 7f * s, center = o(9f, 9f), style = linea)
                drawLine(color, o(9f, 9f), o(9f, 5f), strokeWidth = 2f * s)
                drawLine(color, o(9f, 9f), o(12f, 11f), strokeWidth = 2f * s)
            }
            "calendario" -> {
                drawRect(color, topLeft = o(2f, 4f), size = Size(14f * s, 12f * s), style = linea)
                drawLine(color, o(2f, 8f), o(16f, 8f), strokeWidth = 2f * s)
                drawLine(color, o(6f, 2f), o(6f, 5f), strokeWidth = 2f * s)
                drawLine(color, o(12f, 2f), o(12f, 5f), strokeWidth = 2f * s)
            }
            "grafica" -> {
                drawRect(color, topLeft = o(3f, 9f), size = Size(3f * s, 7f * s))
                drawRect(color, topLeft = o(8f, 5f), size = Size(3f * s, 11f * s))
                drawRect(color, topLeft = o(13f, 11f), size = Size(3f * s, 5f * s))
            }
            "trofeo" -> {
                drawArc(color, 0f, 180f, false, topLeft = o(3f, -2f), size = Size(12f * s, 13f * s), style = linea)
                drawLine(color, o(3f, 4f), o(15f, 4f), strokeWidth = 2f * s)
                drawLine(color, o(9f, 11f), o(9f, 14f), strokeWidth = 2f * s)
                drawLine(color, o(5f, 16f), o(13f, 16f), strokeWidth = 2f * s)
            }
            "ajustes" -> {
                drawCircle(color, radius = 6f * s, center = o(9f, 9f), style = linea)
                drawCircle(color, radius = 2f * s, center = o(9f, 9f))
            }
        }
    }
}

// ── Selector desplegable ───────────────────────────────────────────
@Composable
fun Selector(
    etiqueta: String,
    opciones: List<String>,
    seleccion: String,
    alCambiar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPaleta.current
    var abierto by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(etiqueta, fontSize = 12.sp, color = p.gris)
        Box {
            OutlinedButton(
                onClick = { abierto = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, p.borde),
            ) {
                Text(seleccion, color = p.tinta, modifier = Modifier.weight(1f), maxLines = 1)
                Text("▾", color = p.primario)
            }
            DropdownMenu(expanded = abierto, onDismissRequest = { abierto = false }) {
                opciones.forEach { opcion ->
                    DropdownMenuItem(
                        text = { Text(opcion, color = p.tinta) },
                        onClick = {
                            abierto = false
                            alCambiar(opcion)
                        },
                    )
                }
            }
        }
    }
}

// ── Botones ────────────────────────────────────────────────────────
@Composable
fun BotonPrimario(texto: String, alPulsar: () -> Unit, modifier: Modifier = Modifier, habilitado: Boolean = true) {
    val p = LocalPaleta.current
    Button(
        onClick = alPulsar, enabled = habilitado, modifier = modifier, shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.primario, contentColor = p.sobrePrimario),
    ) { Text(texto, fontWeight = FontWeight.Bold) }
}

@Composable
fun BotonAcento(texto: String, alPulsar: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaleta.current
    Button(
        onClick = alPulsar, modifier = modifier, shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = p.acento, contentColor = p.sobreAcento),
    ) { Text(texto, fontWeight = FontWeight.Bold) }
}

@Composable
fun BotonSecundario(texto: String, alPulsar: () -> Unit, modifier: Modifier = Modifier, color: Color? = null) {
    val p = LocalPaleta.current
    val c = color ?: p.primario
    OutlinedButton(
        onClick = alPulsar, modifier = modifier, shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, c),
    ) { Text(texto, color = c, fontWeight = FontWeight.Bold) }
}

// ── Tarjeta con borde ──────────────────────────────────────────────
@Composable
fun Caja(
    modifier: Modifier = Modifier,
    borde: Color? = null,
    fondo: Color? = null,
    contenido: @Composable () -> Unit,
) {
    val p = LocalPaleta.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = fondo ?: p.superficie,
        border = BorderStroke(if (borde != null) 2.dp else 1.dp, borde ?: p.borde),
    ) { contenido() }
}

@Composable
fun Pildora(texto: String, fondo: Color, letra: Color = Color.White, modifier: Modifier = Modifier) {
    Text(
        texto, color = letra, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(fondo).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
fun Chip(texto: String, alPulsar: () -> Unit) {
    val p = LocalPaleta.current
    Text(
        texto, color = p.tinta, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.primarioSuave)
            .clickable { alPulsar() }.padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

// ── Anillo de porcentaje ───────────────────────────────────────────
@Composable
fun Anillo(porcentaje: Int?, color: Color, tamano: Dp = 56.dp) {
    val p = LocalPaleta.current
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(tamano)) {
        Canvas(modifier = Modifier.size(tamano)) {
            val grosor = size.width * 0.11f
            val area = Size(size.width - grosor, size.height - grosor)
            val inicio = Offset(grosor / 2, grosor / 2)
            drawArc(p.borde, 0f, 360f, false, topLeft = inicio, size = area, style = Stroke(grosor))
            if (porcentaje != null && porcentaje > 0) {
                drawArc(color, -90f, 360f * porcentaje.coerceAtMost(100) / 100f, false, topLeft = inicio,
                    size = area, style = Stroke(grosor, cap = StrokeCap.Round))
            }
        }
        Text(if (porcentaje == null) "—" else "$porcentaje%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.tinta)
    }
}

// ── Confeti de celebración ─────────────────────────────────────────
@Composable
fun Confeti(titulo: String, modifier: Modifier = Modifier) {
    val p = LocalPaleta.current
    val colores = listOf(Color(0xFF2E7D6B), Color(0xFF3B6EA8), Color(0xFFB5527A), Color(0xFFC0632B),
        Color(0xFF6A5ACD), Color(0xFFE9A23B), Color(0xFF2E7D32))
    val piezas = remember {
        List(70) { Triple(Random.nextFloat(), Random.nextFloat() * -1f, colores[Random.nextInt(colores.size)]) }
    }
    val avance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { avance.animateTo(1f, animationSpec = tween(1800, easing = LinearEasing)) }
    Box(modifier = modifier.fillMaxWidth().height(130.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSizeCompat()) {
            piezas.forEachIndexed { i, (x, y, color) ->
                val px = x * size.width + (i % 5 - 2) * 12f * avance.value
                val py = (y + avance.value * 1.6f) * size.height
                if (py in 0f..size.height) drawRect(color, topLeft = Offset(px, py), size = Size(14f, 8f))
            }
        }
        Text(titulo, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.acentoTexto, textAlign = TextAlign.Center)
    }
}

/** Equivalente a matchParentSize para usar dentro de un Box sin importar BoxScope. */
fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().height(130.dp))

// ── Barra de progreso simple ───────────────────────────────────────
@Composable
fun Barra(fraccion: Float, color: Color, fondo: Color, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)).background(fondo)) {
        Box(modifier = Modifier.fillMaxWidth(fraccion.coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

// ── Muestras de color para los temas ───────────────────────────────
@Composable
fun MuestrasColor(colores: List<String>, seleccionado: String, alElegir: (String) -> Unit) {
    val p = LocalPaleta.current
    Column {
        colores.chunked(8).forEach { fila ->
            Row {
                fila.forEach { c ->
                    Box(
                        modifier = Modifier.padding(3.dp).size(32.dp).clip(CircleShape)
                            .border(if (c == seleccionado) 3.dp else 0.dp, if (c == seleccionado) p.tinta else Color.Transparent, CircleShape)
                            .padding(4.dp).clip(CircleShape).background(hex(c)).clickable { alElegir(c) },
                    )
                }
            }
        }
    }
}

@Composable
fun Separador(alto: Dp = 12.dp) = Spacer(Modifier.height(alto))

@Composable
fun SeparadorAncho(ancho: Dp = 8.dp) = Spacer(Modifier.width(ancho))
