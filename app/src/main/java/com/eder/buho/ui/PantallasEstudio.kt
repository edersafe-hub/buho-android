package com.eder.buho.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eder.buho.BuhoViewModel
import com.eder.buho.objetos
import com.eder.buho.textoONulo

// ════════════════════════════════════════════════════════════════════
// Tarjetas de repaso (con animación de volteo)
// ════════════════════════════════════════════════════════════════════
@Composable
fun PantallaTarjetas(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val documentos = listOf("Todo el tema") + vm.estado.documentos.map { it.nombre }
    val rotacion by animateFloatAsState(if (vm.volteada) 180f else 0f, tween(420), label = "volteo")
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Text("Repaso inteligente: lo que dominas vuelve en 1, 3, 7, 15 y 30 días; lo que fallas, mañana.",
            color = p.gris, fontSize = 13.sp)
        Separador(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Selector("Tarjetas", listOf("Repaso de hoy", "Todas"), vm.cfgSeleccion, { vm.cfgSeleccion = it }, Modifier.weight(1f))
            Selector("Dirección", listOf("Mixta", "Concepto → significado", "Significado → concepto"),
                vm.cfgDireccion, { vm.cfgDireccion = it }, Modifier.weight(1f))
        }
        Separador(6.dp)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Selector("Documento", documentos, if (vm.cfgDocTarjetas in documentos) vm.cfgDocTarjetas else "Todo el tema",
                { vm.cfgDocTarjetas = it }, Modifier.weight(1f))
            BotonPrimario("Empezar", { vm.iniciarTarjetas() })
        }
        Separador(6.dp)
        Row {
            Text(vm.infoRepaso, color = p.acentoTexto, fontSize = 12.sp, modifier = Modifier.weight(1f))
            if (vm.cartas.isNotEmpty()) {
                Text("Pendientes: ${vm.cartas.size} · Dominadas: ${vm.sabidas}/${vm.totalCartas}",
                    color = p.gris, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Separador(8.dp)
        val carta = vm.cartas.firstOrNull()
        if (carta == null) {
            Caja(Modifier.fillMaxWidth().weight(1f)) {
                Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(vm.mensajeTarjetas, color = p.tinta, fontSize = 18.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            val mostrarReverso = rotacion > 90f
            val texto = if (mostrarReverso) carta.optString("reverso") else carta.optString("frente")
            val lado = if (mostrarReverso) carta.optString("lado_reverso") else carta.optString("lado_frente")
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .graphicsLayer {
                        rotationY = rotacion
                        cameraDistance = 14f * density
                    }
                    .clickable { vm.volteada = !vm.volteada },
            ) {
                Caja(
                    Modifier.fillMaxSize().graphicsLayer { rotationY = if (mostrarReverso) 180f else 0f },
                    borde = if (mostrarReverso) p.acento else p.primarioSuave,
                    fondo = if (mostrarReverso) p.acentoSuave else p.superficie,
                ) {
                    Column(
                        Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(lado, color = if (mostrarReverso) p.acentoTexto else p.primario, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Separador(12.dp)
                        Text(
                            texto, color = p.tinta, textAlign = TextAlign.Center,
                            fontSize = if (texto.length > 60) 17.sp else 26.sp,
                            fontWeight = if (texto.length > 60) FontWeight.Normal else FontWeight.Bold,
                        )
                        Separador(12.dp)
                        Text("Toca la tarjeta para voltearla", color = p.gris, fontSize = 11.sp)
                    }
                }
            }
            Separador(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BotonSecundario("Repasar otra vez", { vm.calificarTarjeta(false) }, Modifier.weight(1f))
                BotonPrimario("Ya me la sé ✓", { vm.calificarTarjeta(true) }, Modifier.weight(1f))
            }
            Text("🔊 Escuchar", color = p.primario, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally).clickable { vm.escuchar(texto) }.padding(8.dp))
        }
    }
}

// ════════════════════════════════════════════════════════════════════
// Modo enfoque
// ════════════════════════════════════════════════════════════════════
@Composable
fun PantallaEnfoque(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val color = if (vm.modoEnfoque == "enfoque") p.primario else p.acento
    val fondo = if (vm.modoEnfoque == "enfoque") p.primarioSuave else p.acentoSuave
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Vuelos de concentración con descansos cortos y uno largo cada 4 vuelos. El tiempo se suma al tema activo.",
            color = p.gris, fontSize = 13.sp, textAlign = TextAlign.Center)
        Separador(16.dp)
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(250.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val grosor = 18.dp.toPx()
                val area = Size(size.width - grosor, size.height - grosor)
                val inicio = Offset(grosor / 2, grosor / 2)
                drawArc(fondo, 0f, 360f, false, topLeft = inicio, size = area, style = Stroke(grosor))
                val fraccion = if (vm.totalSegundos > 0) vm.restanteSegundos / vm.totalSegundos.toFloat() else 0f
                if (fraccion > 0f) {
                    drawArc(color, -90f, 360f * fraccion, false, topLeft = inicio, size = area,
                        style = Stroke(grosor, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val m = vm.restanteSegundos / 60
                val s = vm.restanteSegundos % 60
                Text("${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}",
                    fontSize = 50.sp, fontWeight = FontWeight.Bold, color = p.tinta)
                Text(
                    when (vm.modoEnfoque) {
                        "enfoque" -> "VUELO"
                        "largo" -> "DESCANSO LARGO"
                        else -> "DESCANSO"
                    },
                    color = color, fontWeight = FontWeight.Bold,
                )
            }
        }
        Separador(14.dp)
        Ajuste("Vuelo", vm.minVuelo, { vm.ajustarMinutos("vuelo", -5) }, { vm.ajustarMinutos("vuelo", 5) })
        Ajuste("Descanso", vm.minDescanso, { vm.ajustarMinutos("descanso", -1) }, { vm.ajustarMinutos("descanso", 1) })
        Ajuste("Descanso largo", vm.minLargo, { vm.ajustarMinutos("largo", -5) }, { vm.ajustarMinutos("largo", 5) })
        Separador(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonPrimario(
                when {
                    vm.corriendo -> "Pausar"
                    vm.restanteSegundos < vm.totalSegundos -> "Continuar"
                    else -> "Iniciar"
                },
                { vm.iniciarPausarEnfoque() },
            )
            BotonSecundario("Reiniciar", { vm.reiniciarEnfoque() })
            BotonSecundario("Saltar", { vm.terminarBloque() })
        }
        Separador(14.dp)
        Text((0 until 4).joinToString("   ") { if (it < vm.vuelosSesion % 4) "●" else "○" }, color = p.primario, fontSize = 22.sp)
        Separador(6.dp)
        if (vm.avisoEnfoque.isNotBlank()) {
            Text(vm.avisoEnfoque, color = p.primario, textAlign = TextAlign.Center)
        } else {
            Text("Vuelos completados en este tema: ${vm.vuelosTema} · cada 4 vuelos toca descanso largo",
                color = p.gris, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Ajuste(nombre: String, valor: Int, menos: () -> Unit, mas: () -> Unit) {
    val p = LocalPaleta.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text("$nombre (min)", color = p.gris, modifier = Modifier.width(140.dp))
        Text("−", fontSize = 24.sp, color = p.primario, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { menos() }.padding(horizontal = 14.dp))
        Text("$valor", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.tinta,
            textAlign = TextAlign.Center, modifier = Modifier.width(44.dp))
        Text("+", fontSize = 24.sp, color = p.primario, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { mas() }.padding(horizontal = 14.dp))
    }
}

// ════════════════════════════════════════════════════════════════════
// Mi plan de estudio
// ════════════════════════════════════════════════════════════════════
@Composable
fun PantallaPlan(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val plan = vm.plan
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column {
                Text("Pon la fecha de tu examen y Búho reparte el tema por días, con repasos y un simulacro.",
                    color = p.gris, fontSize = 13.sp)
                Separador(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = vm.textoFecha, onValueChange = { vm.textoFecha = it }, singleLine = true,
                        label = { Text("Fecha del examen (dd/mm/aaaa)") }, modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp), colors = campoColores(),
                    )
                    SeparadorAncho()
                    BotonPrimario("Guardar", { vm.guardarFecha() })
                }
                Text("Quitar fecha", color = p.gris, fontSize = 13.sp, modifier = Modifier.clickable { vm.quitarFecha() }.padding(6.dp))
                Separador(6.dp)
                val encabezado = when {
                    plan == null -> ""
                    plan.isNull("tema") -> "Elige un tema en «Mis temas» para planearlo."
                    plan.isNull("fecha") -> "«${plan.optString("tema")}» aún no tiene fecha de examen."
                    plan.optInt("faltan") < 0 -> "La fecha del examen ya pasó. Pon una nueva."
                    else -> (if (plan.optInt("faltan") == 0) "¡Hoy es el examen!" else "Faltan ${plan.optInt("faltan")} día(s)") +
                        "  ·  ${plan.optInt("completados")} de ${plan.optJSONArray("dias").objetos().size} días completados"
                }
                Text(encabezado, color = p.primario, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
        val dias = plan?.optJSONArray("dias").objetos()
        items(dias, key = { it.optString("iso") }) { dia ->
            val hoy = dia.optBoolean("hoy")
            val hecho = dia.optBoolean("hecho")
            Caja(Modifier.fillMaxWidth(), borde = if (hoy) p.acento else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.width(74.dp).height(80.dp).background(if (hoy) p.acentoSuave else p.primarioSuave),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(dia.optString("dia"), color = if (hoy) p.acentoTexto else p.primario, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(dia.optString("fecha"), color = p.tinta, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f).padding(10.dp)) {
                        Text(dia.optString("titulo"), color = if (hecho) p.gris else p.tinta, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(dia.optString("detalle"), color = p.gris, fontSize = 12.sp)
                    }
                    Text(
                        if (hecho) "✓ Hecho" else "Marcar",
                        color = if (hecho) p.ok else p.primario, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.padding(end = 8.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (hecho) p.okSuave else p.superficie)
                            .clickable { vm.alternarHecho(dia.optString("iso")) }.padding(8.dp),
                    )
                }
            }
        }
    }
}

@Suppress("unused")
private fun fechaTexto(vm: BuhoViewModel): String? = vm.plan?.textoONulo("fecha")

@Suppress("unused")
private val sinRelleno = Modifier.fillMaxHeight()
