package com.eder.buho.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eder.buho.BuhoViewModel
import com.eder.buho.Solicitud
import com.eder.buho.decimalONulo
import com.eder.buho.enteroONulo
import com.eder.buho.objetos
import com.eder.buho.textoONulo
import org.json.JSONObject

// ════════════════════════════════════════════════════════════════════
// Mi progreso
// ════════════════════════════════════════════════════════════════════
@Composable
fun PantallaProgreso(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    var confirmar by remember { mutableStateOf(false) }
    val datos = vm.progreso
    val nombres = listOf("Todos los temas") + vm.estado.temas.map { it.nombre }
    val seleccion = vm.estado.temas.firstOrNull { it.id == vm.progresoTema }?.nombre ?: "Todos los temas"
    val colorTema = datos?.textoONulo("color")?.let { hex(it) } ?: p.primario

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
        Selector("Ver", nombres, seleccion, { nombre ->
            vm.progresoTema = vm.estado.temas.firstOrNull { it.nombre == nombre }?.id ?: ""
            vm.cargarProgreso()
        })
        Separador(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonPrimario("Reporte PDF", { vm.solicitud = Solicitud("pdf_progreso") }, Modifier.weight(1f))
            BotonSecundario("Reiniciar", { confirmar = true }, Modifier.weight(1f))
        }
        Separador(12.dp)
        if (datos == null) {
            Text("Cargando…", color = p.gris)
            return@Column
        }
        val s = datos.optJSONObject("stats") ?: JSONObject()
        val indicadores = listOf(
            "Documentos" to s.optInt("documentos").toString(),
            "Exámenes" to s.optInt("examenes").toString(),
            "Promedio" to (s.enteroONulo("promedio")?.let { "$it%" } ?: "—"),
            "Vuelos" to s.optInt("vuelos").toString(),
            "Min. enfoque" to s.optInt("minutos").toString(),
            "Tarjetas" to s.optInt("tarjetas").toString(),
            "Días seguidos" to s.optInt("dias").toString(),
        )
        indicadores.chunked(3).forEach { fila ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                fila.forEach { (titulo, valor) ->
                    Caja(Modifier.weight(1f)) {
                        Column(Modifier.padding(vertical = 10.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(valor, color = colorTema, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(titulo, color = p.gris, fontSize = 11.sp)
                        }
                    }
                }
                repeat(3 - fila.size) { Box(Modifier.weight(1f)) }
            }
        }
        Separador(4.dp)
        Tarjeta("Evolución de tus calificaciones") { GraficaLinea(datos) }
        Separador(10.dp)
        Tarjeta("Respuestas por tipo de pregunta") { GraficaDona(datos) }
        Separador(10.dp)
        Tarjeta("Constancia (últimas 20 semanas)") { MapaCalor(datos) }
        Separador(10.dp)
        Tarjeta(if (vm.progresoTema.isEmpty()) "Dominio por tema" else "Últimos exámenes") { GraficaBarras(datos) }
        Separador(8.dp)
        Text(datos.optString("detalle"), color = p.gris, fontSize = 12.sp)
    }

    if (confirmar) {
        AlertDialog(
            onDismissRequest = { confirmar = false },
            title = { Text("¿Reiniciar el progreso?", color = p.tinta) },
            text = { Text("Se borran exámenes, retos, vuelos, tarjetas y repaso de la vista elegida. Los temas, sus documentos y tus logros se conservan.", color = p.tinta) },
            confirmButton = { TextButton(onClick = { vm.reiniciarProgreso(); confirmar = false }) { Text("Reiniciar", color = p.rojo) } },
            dismissButton = { TextButton(onClick = { confirmar = false }) { Text("Cancelar", color = p.primario) } },
            containerColor = p.superficie,
        )
    }
}

@Composable
private fun Tarjeta(titulo: String, contenido: @Composable () -> Unit) {
    val p = LocalPaleta.current
    Caja(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(titulo, color = p.tinta, fontWeight = FontWeight.Bold)
            Separador(8.dp)
            contenido()
        }
    }
}

@Composable
private fun GraficaLinea(datos: JSONObject) {
    val p = LocalPaleta.current
    val puntos = datos.optJSONArray("linea").objetos()
    if (puntos.size < 2) {
        Text("Haz al menos 2 exámenes para ver tu evolución.", color = p.gris, fontSize = 13.sp)
        return
    }
    val valores = puntos.map { it.optDouble("valor").toFloat() }
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        for (nivel in listOf(0f, 0.5f, 1f)) {
            val y = size.height * (1f - nivel)
            drawLine(p.borde, Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
        }
        val paso = size.width / (valores.size - 1)
        val camino = Path()
        val relleno = Path().apply { moveTo(0f, size.height) }
        valores.forEachIndexed { i, v ->
            val x = i * paso
            val y = size.height * (1f - v / 100f)
            if (i == 0) camino.moveTo(x, y) else camino.lineTo(x, y)
            relleno.lineTo(x, y)
        }
        relleno.lineTo(size.width, size.height)
        relleno.close()
        drawPath(relleno, p.primarioSuave)
        drawPath(camino, p.primario, style = Stroke(width = 5f))
        valores.forEachIndexed { i, v ->
            val centro = Offset(i * paso, size.height * (1f - v / 100f))
            drawCircle(p.superficie, 9f, centro)
            drawCircle(p.primario, 9f, centro, style = Stroke(4f))
        }
    }
    Row {
        Text(puntos.first().optString("fecha"), color = p.gris, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text("Último: ${valores.last().toInt()}%", color = p.tinta, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private val COLORES_DONA = listOf(Color(0xFF2E7D6B), Color(0xFFE9A23B), Color(0xFF3B6EA8), Color(0xFFB5527A),
    Color(0xFF6A5ACD), Color(0xFF2B8A9A))

@Composable
private fun GraficaDona(datos: JSONObject) {
    val p = LocalPaleta.current
    val tipos = datos.optJSONArray("dona").objetos()
    if (tipos.isEmpty()) {
        Text("Aún no hay respuestas.", color = p.gris, fontSize = 13.sp)
        return
    }
    val total = tipos.sumOf { it.optInt("n") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(130.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                var inicio = -90f
                val grosor = size.width * 0.2f
                tipos.forEachIndexed { i, t ->
                    val barrido = 360f * t.optInt("n") / total
                    drawArc(COLORES_DONA[i % COLORES_DONA.size], inicio, barrido - 1.5f, false,
                        topLeft = Offset(grosor / 2, grosor / 2), size = Size(size.width - grosor, size.height - grosor),
                        style = Stroke(grosor))
                    inicio += barrido
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$total", color = p.tinta, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("respuestas", color = p.gris, fontSize = 10.sp)
            }
        }
        Column(Modifier.padding(start = 14.dp)) {
            tipos.forEachIndexed { i, t ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(COLORES_DONA[i % COLORES_DONA.size]))
                    Text("  ${t.optString("tipo")} (${t.optInt("n")}): ${t.optDouble("porcentaje").toInt()}%",
                        color = p.tinta, fontSize = 12.sp)
                }
            }
            Text("% = aciertos", color = p.gris, fontSize = 10.sp)
        }
    }
}

@Composable
private fun MapaCalor(datos: JSONObject) {
    val p = LocalPaleta.current
    val arreglo = datos.optJSONArray("calor")
    val niveles = if (arreglo == null) emptyList() else (0 until arreglo.length()).map { arreglo.getInt(it) }
    val stats = datos.optJSONObject("stats") ?: JSONObject()
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val semanas = 20
        val celda = minOf(size.width / semanas, size.height / 7) - 3f
        niveles.forEachIndexed { i, nivel ->
            if (nivel < 0) return@forEachIndexed
            val semana = i / 7
            val dia = i % 7
            val color = if (nivel == 0) p.borde else lerp(p.borde, p.primario, nivel / 4f)
            drawRect(color, topLeft = Offset(semana * (celda + 3f), dia * (celda + 3f)), size = Size(celda, celda))
        }
    }
    Separador(6.dp)
    Text("${stats.optInt("dias")} día(s) seguidos estudiando", color = p.primario, fontWeight = FontWeight.Bold, fontSize = 14.sp)
}

@Composable
private fun GraficaBarras(datos: JSONObject) {
    val p = LocalPaleta.current
    val barras = datos.optJSONArray("barras").objetos()
    if (barras.isEmpty()) {
        Text("Crea un tema y haz exámenes para ver tu avance aquí.", color = p.gris, fontSize = 13.sp)
        return
    }
    Row(Modifier.fillMaxWidth().height(170.dp), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        barras.forEach { b ->
            val valor = b.decimalONulo("valor")
            val color = b.textoONulo("color")?.let { hex(it) } ?: when {
                valor == null -> p.borde
                valor >= 80 -> p.ok
                valor >= 60 -> p.acento
                else -> p.rojo
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(valor?.let { "${it.toInt()}%" } ?: "—", color = p.tinta, fontSize = 11.sp)
                Box(
                    Modifier.fillMaxWidth(0.7f).height((120 * ((valor ?: 0.0) / 100.0)).toInt().coerceAtLeast(2).dp)
                        .background(color),
                )
                Text(b.optString("etiqueta"), color = p.gris, fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

// ════════════════════════════════════════════════════════════════════
// Logros
// ════════════════════════════════════════════════════════════════════
@Composable
fun PantallaLogros(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val ganados = vm.logros.count { it.optBoolean("ganado") }
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Text("Desbloqueaste $ganados de ${vm.logros.size} logros", color = p.primario, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Separador(6.dp)
        Barra(if (vm.logros.isEmpty()) 0f else ganados / vm.logros.size.toFloat(), p.primario, p.primarioSuave)
        Separador(10.dp)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.logros) { logro ->
                val ganado = logro.optBoolean("ganado")
                Caja(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(60.dp).clip(CircleShape).background(if (ganado) p.acento else p.borde),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (ganado) logro.optString("simbolo") else "?", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                color = if (ganado) p.sobreAcento else p.gris)
                        }
                        Separador(6.dp)
                        Text(logro.optString("nombre"), color = if (ganado) p.tinta else p.gris, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center)
                        Text(logro.optString("descripcion"), color = p.gris, fontSize = 11.sp, textAlign = TextAlign.Center)
                        Text(if (ganado) "Ganado: ${logro.optString("fecha")}" else "Bloqueado",
                            color = if (ganado) p.acentoTexto else p.gris, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
