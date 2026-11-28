package com.eder.buho.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eder.buho.BuhoViewModel
import com.eder.buho.Mensaje
import com.eder.buho.Solicitud

private val ATAJOS = listOf(
    "Mis temas" to "mis temas", "Resumen" to "resumen", "Conceptos" to "conceptos",
    "Examen" to "examen", "Reto" to "reto", "Tarjetas" to "tarjetas",
    "¿Qué me toca hoy?" to "qué me toca hoy", "Ayuda" to "ayuda",
)

@Composable
fun PantallaChat(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val lista = rememberLazyListState()
    val total = vm.mensajes.size + if (vm.escribiendo) 1 else 0
    LaunchedEffect(total) {
        if (total > 0) lista.animateScrollToItem(total - 1)
    }

    fun enviar() {
        val texto = vm.textoChat
        vm.textoChat = ""
        vm.enviar(texto)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            state = lista,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(vm.mensajes, key = { it.id }) { mensaje -> Burbuja(mensaje, vm.estado.nombre) }
            if (vm.escribiendo) {
                item { Text("Búho está escribiendo…", color = p.gris, fontSize = 12.sp, modifier = Modifier.padding(6.dp)) }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(ATAJOS) { (texto, orden) -> Chip(texto) { vm.enviar(orden) } }
        }
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = vm.textoChat,
                onValueChange = { vm.textoChat = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Escribe un mensaje…", color = p.gris) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { enviar() }),
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.primario, unfocusedBorderColor = p.borde,
                    focusedTextColor = p.tinta, unfocusedTextColor = p.tinta,
                    focusedContainerColor = p.superficie, unfocusedContainerColor = p.superficie,
                    cursorColor = p.primario,
                ),
            )
            TextButton(onClick = { vm.solicitud = Solicitud("dictar", "chat") }) {
                Text("🎤", fontSize = 20.sp)
            }
            BotonPrimario("Enviar", { enviar() })
        }
    }
}

@Composable
private fun Burbuja(mensaje: Mensaje, nombre: String?) {
    val p = LocalPaleta.current
    val aparicion = remember(mensaje.id) { Animatable(if (mensaje.deUsuario) 1f else 0f) }
    LaunchedEffect(mensaje.id) { aparicion.animateTo(1f, tween(280)) }
    Column(
        Modifier.fillMaxWidth().alpha(aparicion.value),
        horizontalAlignment = if (mensaje.deUsuario) Alignment.End else Alignment.Start,
    ) {
        Text(
            (if (mensaje.deUsuario) (nombre ?: "Tú") else "Búho") + "  ·  " + mensaje.hora,
            color = p.gris, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (mensaje.deUsuario) p.primario else p.superficie,
            border = if (mensaje.deUsuario) null else BorderStroke(1.dp, p.borde),
            modifier = Modifier.widthIn(max = 330.dp),
        ) {
            Text(
                mensaje.texto,
                color = if (mensaje.deUsuario) p.sobrePrimario else p.tinta,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}
