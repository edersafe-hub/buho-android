@file:OptIn(ExperimentalMaterial3Api::class)

package com.eder.buho

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eder.buho.ui.Buho
import com.eder.buho.ui.BuhoTema
import com.eder.buho.ui.Caja
import com.eder.buho.ui.IconoMenu
import com.eder.buho.ui.LocalPaleta
import com.eder.buho.ui.PALETAS
import com.eder.buho.ui.PantallaChat
import com.eder.buho.ui.PantallaEnfoque
import com.eder.buho.ui.PantallaExamen
import com.eder.buho.ui.PantallaLogros
import com.eder.buho.ui.PantallaPlan
import com.eder.buho.ui.PantallaProgreso
import com.eder.buho.ui.PantallaTarjetas
import com.eder.buho.ui.PantallaTemas
import com.eder.buho.ui.Separador
import com.eder.buho.ui.hex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: BuhoViewModel = viewModel()
            BuhoTema(vm.estado.apariencia) {
                Raiz(vm, cerrar = { finish() })
            }
        }
    }
}

@Composable
fun Raiz(vm: BuhoViewModel, cerrar: () -> Unit) {
    // ── selectores de archivos, PDF y dictado ─────────────────────
    var temaDocs by remember { mutableStateOf<String?>(null) }
    var temaExportar by remember { mutableStateOf("") }
    var destinoDictado by remember { mutableStateOf("chat") }
    val crearDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.documentosParaCrear(uris)
    }
    val agregarDocs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.agregarDocumentos(temaDocs, uris)
    }
    val importar = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importarTema(uri)
    }
    val exportar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportarTema(temaExportar, uri)
    }
    val pdfExamen = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.exportarPdfExamen(uri)
    }
    val pdfProgreso = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.exportarPdfProgreso(uri)
    }
    val dictado = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { resultado ->
        val texto = resultado.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (texto != null) vm.dictadoRecibido(destinoDictado, texto)
    }

    LaunchedEffect(vm.solicitud) {
        val s = vm.solicitud ?: return@LaunchedEffect
        vm.solicitud = null
        try {
            when (s.tipo) {
                "salir" -> {
                    delay(1500)
                    cerrar()
                }
                "crear_docs" -> crearDocs.launch(arrayOf("*/*"))
                "agregar_docs" -> {
                    temaDocs = s.dato
                    agregarDocs.launch(arrayOf("*/*"))
                }
                "importar" -> importar.launch(arrayOf("*/*"))
                "exportar_tema" -> {
                    temaExportar = s.dato ?: ""
                    exportar.launch(vm.nombreExportacion(temaExportar))
                }
                "pdf_examen" -> pdfExamen.launch("Examen Búho.pdf")
                "pdf_progreso" -> pdfProgreso.launch("Progreso Búho.pdf")
                "dictar" -> {
                    destinoDictado = s.dato ?: "chat"
                    dictado.launch(
                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla ahora")
                    )
                }
            }
        } catch (_: ActivityNotFoundException) {
            vm.aviso("No disponible", "Tu celular no tiene una app para esta acción.")
        }
    }

    if (!vm.listo) {
        PantallaCarga(vm.errorInicio)
    } else {
        Principal(vm)
    }
}

@Composable
fun PantallaCarga(error: String?) {
    val p = LocalPaleta.current
    Box(Modifier.fillMaxSize().background(p.lateral), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Buho("normal", Modifier.size(130.dp))
            Text("Búho", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("Tu asistente inteligente de estudio", color = p.lateralTexto, fontSize = 15.sp)
            Separador(24.dp)
            if (error == null) {
                CircularProgressIndicator(color = p.acento)
                Separador(10.dp)
                Text("Cargando tus temas…", color = p.lateralTexto, fontSize = 13.sp)
            } else {
                Text("No pude iniciar el motor:\n$error", color = p.acento, modifier = Modifier.padding(24.dp))
            }
        }
    }
}

@Composable
fun Principal(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val cajon = rememberDrawerState(DrawerValue.Closed)
    val alcance = rememberCoroutineScope()
    var verApariencia by remember { mutableStateOf(false) }
    var parpadeo by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(3500, 7000))
            if (vm.animo == "normal") {
                parpadeo = true
                delay(160)
                parpadeo = false
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = cajon,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = p.lateral, modifier = Modifier.width(290.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Buho(if (parpadeo) "parpadeo" else vm.animo, Modifier.size(54.dp))
                        Column(Modifier.padding(start = 8.dp)) {
                            Text("Búho", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text(vm.estado.nombre?.let { "Estudiante: $it" } ?: "Asistente de estudio",
                                color = p.lateralTexto, fontSize = 12.sp)
                        }
                    }
                    Separador(14.dp)
                    Text("MENÚ", color = p.lateralTexto, fontSize = 11.sp, modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
                    Pantalla.entries.forEach { destino ->
                        val activo = destino == vm.pantalla
                        val letra = if (activo) p.sobrePrimario else Color.White
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 1.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (activo) p.primario else p.lateral)
                                .clickable {
                                    vm.irA(destino)
                                    alcance.launch { cajon.close() }
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconoMenu(destino.icono, letra)
                            Text(destino.titulo, color = letra, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                    Separador(14.dp)
                    Text("TEMA ACTIVO", color = p.lateralTexto, fontSize = 11.sp, modifier = Modifier.padding(start = 20.dp, bottom = 6.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(10.dp)).background(p.lateralMedio)
                    ) {
                        Box(Modifier.width(6.dp).size(width = 6.dp, height = 64.dp)
                            .background(vm.estado.temaColor?.let { hex(it) } ?: p.gris))
                        Column(Modifier.padding(10.dp)) {
                            Text(vm.estado.temaNombre ?: "Ninguno", color = Color.White, fontWeight = FontWeight.Bold)
                            val docs = vm.estado.documentos
                            Text(
                                if (vm.estado.temaNombre == null) "Crea o elige uno en «Mis temas»."
                                else "${docs.size} documento(s) · ${docs.sumOf { it.ideas }} ideas",
                                color = p.lateralTexto, fontSize = 12.sp,
                            )
                        }
                    }
                    Separador(14.dp)
                    Text("AJUSTES", color = p.lateralTexto, fontSize = 11.sp, modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { verApariencia = true }.padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconoMenu("ajustes", Color.White)
                        Text("Apariencia: ${vm.estado.apariencia}", color = Color.White,
                            modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { alcance.launch { cajon.close() }; vm.abrirIa() }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconoMenu("chat", Color.White)
                        Text("Inteligencia artificial: " + if (vm.iaLista) "Sí" else "No", color = Color.White,
                            modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Leer respuestas en voz alta", color = Color.White, modifier = Modifier.weight(1f))
                        Switch(
                            checked = vm.estado.voz, onCheckedChange = { vm.alternarVoz() },
                            colors = SwitchDefaults.colors(checkedTrackColor = p.acento, checkedThumbColor = p.sobreAcento),
                        )
                    }
                }
            }
        },
    ) {
        Scaffold(
            containerColor = p.papel,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(vm.pantalla.titulo, fontWeight = FontWeight.Bold, fontSize = 19.sp)
                            vm.estado.temaNombre?.let {
                                Text("Tema: $it", fontSize = 12.sp, color = p.gris, maxLines = 1)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { alcance.launch { cajon.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Menú", tint = p.tinta)
                        }
                    },
                    actions = {
                        Buho(if (parpadeo) "parpadeo" else vm.animo, Modifier.size(46.dp).padding(end = 6.dp))
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = p.superficie, titleContentColor = p.tinta,
                    ),
                )
            },
        ) { relleno ->
            Box(Modifier.padding(relleno).fillMaxSize()) {
                when (vm.pantalla) {
                    Pantalla.TEMAS -> PantallaTemas(vm)
                    Pantalla.CHAT -> PantallaChat(vm)
                    Pantalla.EXAMEN -> PantallaExamen(vm)
                    Pantalla.TARJETAS -> PantallaTarjetas(vm)
                    Pantalla.ENFOQUE -> PantallaEnfoque(vm)
                    Pantalla.PLAN -> PantallaPlan(vm)
                    Pantalla.PROGRESO -> PantallaProgreso(vm)
                    Pantalla.LOGROS -> PantallaLogros(vm)
                }
                Column(
                    Modifier.align(Alignment.TopEnd).padding(10.dp).widthIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vm.avisos.forEach { aviso ->
                        Caja(borde = p.acento, modifier = Modifier.clickable { vm.quitarAviso(aviso) }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(aviso.titulo, color = p.acentoTexto, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(aviso.texto, color = p.tinta, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (vm.mostrarIa) {
        DialogoIa(vm)
    }

    if (verApariencia) {
        AlertDialog(
            onDismissRequest = { verApariencia = false },
            confirmButton = { TextButton(onClick = { verApariencia = false }) { Text("Listo", color = p.primario) } },
            title = { Text("Apariencia", color = p.tinta) },
            text = {
                Column {
                    PALETAS.keys.forEach { nombre ->
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.cambiarApariencia(nombre) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = vm.estado.apariencia == nombre, onClick = { vm.cambiarApariencia(nombre) })
                            Box(Modifier.size(18.dp).clip(RoundedCornerShape(50)).background(PALETAS.getValue(nombre).primario))
                            Text(nombre, color = p.tinta, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            },
            containerColor = p.superficie,
        )
    }
}


@Composable
private fun DialogoIa(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    val abrirEnlace = LocalUriHandler.current
    var verClave by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { vm.mostrarIa = false },
        title = { Text("Inteligencia artificial (Groq)", color = p.tinta, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Con IA, Búho redacta tus exámenes y tarjetas a partir de tus documentos. " +
                        "Es gratis y necesita internet; si no hay conexión o llegas al límite, " +
                        "Búho usa su generador propio.",
                    color = p.tinta, fontSize = 14.sp,
                )
                Separador(8.dp)
                Text("1. Entra a console.groq.com/keys y crea tu cuenta (sin tarjeta).\n" +
                    "2. Toca «Create API Key», copia la clave y pégala aquí.",
                    color = p.gris, fontSize = 13.sp)
                TextButton(onClick = {
                    try { abrirEnlace.openUri("https://console.groq.com/keys") } catch (_: Exception) { }
                }) { Text("Abrir la página de claves", color = p.primario) }
                OutlinedTextField(
                    value = vm.iaClave,
                    onValueChange = { vm.iaClave = it },
                    label = { Text("Clave de API de Groq") },
                    singleLine = true,
                    visualTransformation = if (verClave) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = verClave, onCheckedChange = { verClave = it })
                    Text("Mostrar clave", color = p.tinta, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Usar IA para exámenes y tarjetas", color = p.tinta, fontSize = 14.sp,
                        modifier = Modifier.weight(1f))
                    Switch(checked = vm.iaActiva, onCheckedChange = { vm.iaActiva = it })
                }
                if (vm.iaMensaje.isNotEmpty()) {
                    Separador(6.dp)
                    Text(vm.iaMensaje, color = if (vm.iaMensajeOk) p.ok else p.rojo, fontSize = 13.sp)
                }
                Separador(6.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { vm.probarIa() }, enabled = !vm.iaProbando) {
                        Text(if (vm.iaProbando) "Probando…" else "Probar conexión", color = p.primario)
                    }
                    TextButton(onClick = { vm.quitarClaveIa() }) { Text("Quitar clave", color = p.rojo) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.guardarIa() }) { Text("Guardar", color = p.primario, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { vm.mostrarIa = false }) { Text("Cancelar", color = p.gris) } },
        containerColor = p.superficie,
    )
}
