package com.eder.buho.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eder.buho.BuhoViewModel
import com.eder.buho.RETO
import com.eder.buho.Solicitud
import com.eder.buho.objetos
import com.eder.buho.textos
import org.json.JSONObject

@Composable
fun PantallaExamen(vm: BuhoViewModel) {
    val resultado = vm.resultado
    when {
        resultado != null && resultado.titulo != "Calculando…" -> VistaResultado(vm)
        vm.examenActivo && vm.preguntaActual != null -> VistaPregunta(vm)
        else -> VistaConfiguracion(vm)
    }
}

@Composable
private fun VistaConfiguracion(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val documentos = listOf("Todo el tema") + vm.estado.documentos.map { it.nombre }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Cada examen sale distinto y usa solo los documentos del tema activo.", color = p.gris, fontSize = 14.sp)
        Separador(14.dp)
        Selector("Tipo de examen", vm.estado.tiposExamen.ifEmpty { listOf("Mixto") }, vm.cfgTipo, { vm.cfgTipo = it })
        Separador(10.dp)
        Selector("Documento", documentos, if (vm.cfgDoc in documentos) vm.cfgDoc else "Todo el tema", { vm.cfgDoc = it })
        Separador(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Selector("Dificultad", listOf("Fácil", "Normal", "Difícil"), vm.cfgDificultad, { vm.cfgDificultad = it }, Modifier.weight(1f))
            if (vm.cfgTipo != RETO) {
                Selector("Preguntas", listOf("5", "10", "15", "20"), vm.cfgNumero.toString(), { vm.cfgNumero = it.toInt() }, Modifier.weight(1f))
            }
        }
        Separador(18.dp)
        if (vm.ocupado) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = p.primario, modifier = Modifier.size(26.dp))
                Text(if (vm.iaLista && vm.cfgTipo != RETO) "  Búho está preparando tu examen con IA…" else "  Preparando tu examen…", color = p.gris)
            }
        } else {
            BotonPrimario(if (vm.cfgTipo == RETO) "¡Empezar el reto!" else "Comenzar examen", { vm.iniciarExamen() }, Modifier.fillMaxWidth())
        }
        Separador(18.dp)
        Caja(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Tipos de examen", fontWeight = FontWeight.Bold, color = p.tinta)
                Text("Opción múltiple, verdadero o falso, completar escribiendo, preguntas abiertas, relacionar columnas, mixto y «$RETO» (todas las que puedas en 2 minutos).",
                    color = p.gris, fontSize = 13.sp)
                Separador(6.dp)
                Text("Nivel Difícil: opciones más parecidas y tiempo límite por pregunta.", color = p.gris, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun VistaPregunta(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val pregunta = vm.preguntaActual ?: return
    val modo = pregunta.getString("modo")
    val total = vm.preguntas.size
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (vm.esReto) "Pregunta ${vm.indicePregunta + 1}" else "Pregunta ${vm.indicePregunta + 1} de $total",
                color = p.primario, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            )
            if (vm.segundos > 0) {
                val m = vm.segundos / 60
                val s = vm.segundos % 60
                Text(if (m > 0) "⏱ $m:${s.toString().padStart(2, '0')}  " else "⏱ ${vm.segundos} s  ",
                    color = if (vm.segundos <= 5) p.rojo else p.gris, fontWeight = FontWeight.Bold)
            }
            if (vm.racha >= 2) Text("Racha ${vm.racha}  ", color = p.acentoTexto, fontWeight = FontWeight.Bold)
            Text((if (vm.esReto) "Aciertos " else "Puntos ") + vm.formatoPuntos(vm.puntos), color = p.gris, fontWeight = FontWeight.Bold)
        }
        Separador(8.dp)
        if (!vm.esReto) Barra(vm.indicePregunta / total.toFloat(), p.primario, p.primarioSuave)
        Separador(12.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pregunta.optString("etiqueta"), color = p.acentoTexto, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("🔊 Escuchar", color = p.primario, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    val opciones = pregunta.optJSONArray("opciones").textos()
                    vm.escuchar(pregunta.getString("enunciado") + ". " +
                        opciones.mapIndexed { i, o -> "Opción ${i + 1}: $o" }.joinToString(". "))
                }.padding(4.dp))
        }
        Text(pregunta.getString("enunciado"), color = p.tinta, fontSize = 18.sp)
        Separador(12.dp)
        when (modo) {
            "opciones" -> Opciones(vm, pregunta)
            "texto", "abierta" -> Escritura(vm, pregunta, modo == "abierta")
            else -> Relacionar(vm, pregunta)
        }
        vm.calificacion?.let { c ->
            Separador(12.dp)
            val puntos = c.optDouble("puntos")
            val color = when {
                puntos >= 1.0 -> p.ok
                puntos > 0 -> p.acentoTexto
                else -> p.rojo
            }
            val detalle = if (vm.esReto) (if (puntos >= 1.0) "" else "Era: " + c.optString("correcta").take(90))
                          else c.optString("detalle")
            Text((c.optString("encabezado") + "\n" + detalle).trim(), color = color, fontSize = 15.sp)
            if (!vm.esReto) {
                Separador(12.dp)
                BotonPrimario(if (vm.indicePregunta + 1 >= total) "Ver resultado" else "Siguiente →",
                    { vm.siguiente() }, Modifier.fillMaxWidth())
            }
        }
        Separador(20.dp)
        Text("Salir del examen", color = p.gris, fontSize = 13.sp,
            modifier = Modifier.clickable { vm.reiniciarExamenVista() }.padding(6.dp))
    }
}

@Composable
private fun Opciones(vm: BuhoViewModel, pregunta: JSONObject) {
    val p = LocalPaleta.current
    val opciones = pregunta.optJSONArray("opciones").textos()
    val correcta = pregunta.optInt("correcta")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        opciones.forEachIndexed { i, opcion ->
            val (fondo, letra) = when {
                !vm.respondida || vm.calificacion == null -> p.papel to p.tinta
                i == correcta -> p.okSuave to p.ok
                i == vm.respuestaElegida -> p.rojoSuave to p.rojo
                else -> p.papel to p.tinta
            }
            Surface(
                shape = RoundedCornerShape(10.dp), color = fondo, border = BorderStroke(1.dp, p.borde),
                modifier = Modifier.fillMaxWidth().clickable(enabled = !vm.respondida) { vm.contestarOpcion(i) },
            ) {
                Text("${i + 1}.  $opcion", color = letra, fontSize = 15.sp, modifier = Modifier.padding(14.dp))
            }
        }
    }
}

@Composable
private fun Escritura(vm: BuhoViewModel, pregunta: JSONObject, abierta: Boolean) {
    val p = LocalPaleta.current
    pregunta.optString("pista").takeIf { it.isNotBlank() && it != "null" }?.let {
        Text(it, color = p.gris, fontSize = 13.sp)
        Separador(6.dp)
    }
    OutlinedTextField(
        value = vm.textoRespuesta,
        onValueChange = { vm.textoRespuesta = it },
        enabled = !vm.respondida,
        modifier = Modifier.fillMaxWidth().heightIn(min = if (abierta) 120.dp else 56.dp),
        singleLine = !abierta,
        placeholder = { Text(if (abierta) "Escribe tu respuesta con tus palabras…" else "Escribe la palabra…", color = p.gris) },
        keyboardOptions = KeyboardOptions(imeAction = if (abierta) ImeAction.Default else ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.contestarActual() }),
        shape = RoundedCornerShape(12.dp),
        colors = campoColores(),
    )
    if (abierta) {
        Text("Se califica por las ideas clave que menciones (punto completo, medio punto o cero).",
            color = p.gris, fontSize = 12.sp)
    }
    if (!vm.respondida) {
        Separador(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonSecundario("🎤 Dictar", { vm.solicitud = Solicitud("dictar", "abierta") }, Modifier.weight(1f))
            BotonPrimario("Responder", { vm.contestarActual() }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Relacionar(vm: BuhoViewModel, pregunta: JSONObject) {
    val p = LocalPaleta.current
    val terminos = pregunta.optJSONArray("terminos").textos()
    val columnaB = pregunta.optJSONArray("columna_b").textos()
    val marcadas = vm.calificacion?.optJSONArray("marcadas")
    Text("Concepto", color = p.gris, fontSize = 12.sp)
    terminos.forEachIndexed { i, termino ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
            Selector("", listOf("—", "A", "B", "C", "D"), vm.letras[i], { if (!vm.respondida) vm.letras[i] = it }, Modifier.width(88.dp))
            Text(
                "  $termino", fontWeight = FontWeight.Bold, fontSize = 15.sp,
                color = when {
                    marcadas == null -> p.tinta
                    marcadas.optBoolean(i) -> p.ok
                    else -> p.rojo
                },
            )
        }
    }
    Separador(10.dp)
    Text("Descripción", color = p.gris, fontSize = 12.sp)
    columnaB.forEachIndexed { i, descripcion ->
        Caja(Modifier.fillMaxWidth().padding(vertical = 3.dp), fondo = p.papel) {
            Text("${"ABCD"[i]}.  $descripcion", color = p.tinta, fontSize = 14.sp, modifier = Modifier.padding(10.dp))
        }
    }
    if (!vm.respondida) {
        Separador(8.dp)
        BotonPrimario("Revisar", {
            if ("—" in vm.letras) vm.aviso("Relacionar columnas", "Asigna una letra a cada concepto.")
            else vm.contestarActual()
        }, Modifier.fillMaxWidth())
    }
}

@Composable
private fun VistaResultado(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val r = vm.resultado ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Caja(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(r.subtitulo, color = p.acentoTexto, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (r.confeti) Confeti(if (r.reto) "¡Nuevo récord!" else "¡Felicidades!")
                Text(r.titulo, color = p.tinta, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(r.mensaje, color = p.tinta, fontSize = 16.sp)
                if (r.mejorRacha >= 3) {
                    Separador(6.dp)
                    Text("Mejor racha: ${r.mejorRacha} seguidas", color = p.acentoTexto, fontWeight = FontWeight.Bold)
                }
                if (r.errores.isNotEmpty()) {
                    Separador(10.dp)
                    Text("Para repasar (volverán a salir en otros exámenes, con otra redacción):",
                        color = p.tinta, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    r.errores.forEach { Text("•  " + it.replace("\n", "  ").take(170), color = p.tinta, fontSize = 13.sp) }
                } else if (!r.reto) {
                    Separador(10.dp)
                    Text("¡Sin errores!", color = p.ok, fontWeight = FontWeight.Bold)
                }
            }
        }
        Separador(14.dp)
        BotonPrimario(if (r.reto) "Intentar otra vez" else "Otro examen (distinto)", { vm.iniciarExamen() }, Modifier.fillMaxWidth())
        Separador(8.dp)
        BotonSecundario("Exportar resultado a PDF", { vm.solicitud = Solicitud("pdf_examen") }, Modifier.fillMaxWidth())
        Separador(8.dp)
        BotonSecundario("Cambiar tipo de examen", { vm.reiniciarExamenVista() }, Modifier.fillMaxWidth())
    }
}

@Suppress("unused")
private fun JSONObject.listaObjetos(clave: String) = optJSONArray(clave).objetos()
