package com.eder.buho.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eder.buho.BuhoViewModel
import com.eder.buho.Solicitud
import com.eder.buho.TemaResumen

@Composable
fun campoColores() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalPaleta.current.primario,
    unfocusedBorderColor = LocalPaleta.current.borde,
    focusedTextColor = LocalPaleta.current.tinta,
    unfocusedTextColor = LocalPaleta.current.tinta,
    focusedContainerColor = LocalPaleta.current.superficie,
    unfocusedContainerColor = LocalPaleta.current.superficie,
    cursorColor = LocalPaleta.current.primario,
    focusedLabelColor = LocalPaleta.current.primario,
    unfocusedLabelColor = LocalPaleta.current.gris,
)

@Composable
fun PantallaTemas(vm: BuhoViewModel) {
    if (vm.mostrarCrear) {
        FormularioCrear(vm)
        return
    }
    val p = LocalPaleta.current
    var busqueda by remember { mutableStateOf("") }
    var borrar by remember { mutableStateOf<TemaResumen?>(null) }
    var colorDe by remember { mutableStateOf<TemaResumen?>(null) }
    var quitarDoc by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
          Column {
            Text("Cada tema guarda sus propios documentos, exámenes y progreso.", color = p.gris, fontSize = 14.sp)
            Separador(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonAcento("+ Crear tema", { vm.abrirCrear() }, Modifier.weight(1f))
                BotonSecundario("Importar tema", { vm.solicitud = Solicitud("importar") }, Modifier.weight(1f))
            }
            Separador(10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = busqueda, onValueChange = { busqueda = it }, singleLine = true,
                    placeholder = { Text("Buscar en todos mis temas…", color = p.gris) },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp), colors = campoColores(),
                )
                TextButton(onClick = { vm.buscarEnTodos(busqueda) }) { Text("Buscar", color = p.primario, fontWeight = FontWeight.Bold) }
            }
          }
        }
        if (vm.estado.temas.isEmpty()) {
            item {
                Caja(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Buho("feliz", Modifier.size(110.dp))
                        Text("Aún no tienes temas", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.tinta)
                        Text("Crea tu primer tema y sube tus apuntes: documentos, PDF o fotos.",
                            color = p.gris, fontSize = 14.sp, modifier = Modifier.padding(8.dp))
                        BotonAcento("+ Crear mi primer tema", { vm.abrirCrear() })
                    }
                }
            }
        }
        items(vm.estado.temas, key = { it.id }) { tema ->
            TarjetaTema(
                vm = vm, tema = tema, activo = tema.id == vm.estado.temaActivo,
                alBorrar = { borrar = tema }, alColor = { colorDe = tema }, alQuitarDoc = { quitarDoc = it },
            )
        }
    }

    borrar?.let { tema ->
        AlertDialog(
            onDismissRequest = { borrar = null },
            title = { Text("¿Borrar «${tema.nombre}»?", color = p.tinta) },
            text = { Text("Se eliminarán sus documentos copiados, exámenes y progreso. Tus archivos originales no se tocan.", color = p.tinta) },
            confirmButton = { TextButton(onClick = { vm.borrarTema(tema.id); borrar = null }) { Text("Borrar", color = p.rojo) } },
            dismissButton = { TextButton(onClick = { borrar = null }) { Text("Cancelar", color = p.primario) } },
            containerColor = p.superficie,
        )
    }
    colorDe?.let { tema ->
        AlertDialog(
            onDismissRequest = { colorDe = null },
            title = { Text("Color de «${tema.nombre}»", color = p.tinta) },
            text = { MuestrasColor(vm.estado.colores, tema.color) { vm.cambiarColor(tema.id, it); colorDe = null } },
            confirmButton = { TextButton(onClick = { colorDe = null }) { Text("Cerrar", color = p.primario) } },
            containerColor = p.superficie,
        )
    }
    quitarDoc?.let { nombre ->
        AlertDialog(
            onDismissRequest = { quitarDoc = null },
            title = { Text("¿Quitar «$nombre» del tema?", color = p.tinta) },
            confirmButton = { TextButton(onClick = { vm.quitarDocumento(nombre); quitarDoc = null }) { Text("Quitar", color = p.rojo) } },
            dismissButton = { TextButton(onClick = { quitarDoc = null }) { Text("Cancelar", color = p.primario) } },
            containerColor = p.superficie,
        )
    }
}

@Composable
private fun TarjetaTema(
    vm: BuhoViewModel,
    tema: TemaResumen,
    activo: Boolean,
    alBorrar: () -> Unit,
    alColor: () -> Unit,
    alQuitarDoc: (String) -> Unit,
) {
    val p = LocalPaleta.current
    val color = hex(tema.color)
    var menu by remember { mutableStateOf(false) }
    Caja(Modifier.fillMaxWidth(), borde = if (activo) color else null) {
        Column {
            Box(Modifier.fillMaxWidth().height(7.dp).background(color))
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        if (activo) Pildora("ACTIVO", color)
                        Text(tema.nombre, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.tinta)
                        Text("${tema.archivos.size} documento(s) · creado ${tema.creado}", color = p.gris, fontSize = 12.sp)
                        Text(
                            when {
                                tema.dominio == null -> "Sin exámenes todavía"
                                else -> "${tema.examenes} examen(es) · dominio ${tema.dominio}%"
                            },
                            color = color, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        )
                        tema.faltan?.let { faltan ->
                            Text(
                                when {
                                    faltan == 0 -> "Examen hoy"
                                    faltan > 0 -> "Examen en $faltan día(s)"
                                    else -> "La fecha del examen ya pasó"
                                },
                                color = p.acentoTexto, fontSize = 12.sp,
                            )
                        }
                    }
                    Anillo(tema.dominio, color)
                }
                Separador(8.dp)
                if (activo) {
                    vm.estado.documentos.forEach { doc ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("•  ${doc.nombre}", color = p.tinta, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Text("${doc.ideas} ideas", color = p.gris, fontSize = 11.sp)
                            Text(
                                "  ✕", color = p.rojo, fontSize = 14.sp,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { alQuitarDoc(doc.nombre) }.padding(6.dp),
                            )
                        }
                    }
                } else {
                    tema.archivos.take(3).forEach { Text("•  $it", color = p.tinta, fontSize = 13.sp, maxLines = 1) }
                    if (tema.archivos.size > 3) Text("   y ${tema.archivos.size - 3} más…", color = p.gris, fontSize = 12.sp)
                }
                Separador(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (activo) {
                        BotonSecundario("Estudiando ✓", { vm.estudiarTema(tema.id) }, Modifier.weight(1f))
                    } else {
                        BotonPrimario("Estudiar", { vm.estudiarTema(tema.id) }, Modifier.weight(1f))
                    }
                    SeparadorAncho()
                    Box {
                        BotonSecundario("Opciones ▾", { menu = true })
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Agregar documentos") }, onClick = {
                                menu = false
                                vm.solicitud = Solicitud("agregar_docs", tema.id)
                            })
                            DropdownMenuItem(text = { Text("Fecha de examen y plan") }, onClick = {
                                menu = false
                                vm.abrirPlanDe(tema.id)
                            })
                            DropdownMenuItem(text = { Text("Cambiar color") }, onClick = { menu = false; alColor() })
                            DropdownMenuItem(text = { Text("Exportar tema") }, onClick = {
                                menu = false
                                vm.solicitud = Solicitud("exportar_tema", tema.id)
                            })
                            DropdownMenuItem(text = { Text("Borrar tema", color = p.rojo) }, onClick = { menu = false; alBorrar() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormularioCrear(vm: BuhoViewModel) {
    val p = LocalPaleta.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Nuevo tema de estudio", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.tinta)
        Text("Ponle nombre, elige un color y sube los documentos que quieras estudiar. Búho armará tus exámenes, tarjetas, resúmenes y plan solo con ellos.",
            color = p.gris, fontSize = 14.sp)
        Separador(14.dp)
        OutlinedTextField(
            value = vm.nombreNuevo, onValueChange = { vm.nombreNuevo = it }, singleLine = true,
            label = { Text("Nombre del tema") }, modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp), colors = campoColores(),
        )
        Separador(14.dp)
        Text("Color del tema", fontWeight = FontWeight.Bold, color = p.tinta)
        MuestrasColor(vm.estado.colores, vm.colorNuevo) { vm.colorNuevo = it }
        Separador(14.dp)
        Text("Documentos", fontWeight = FontWeight.Bold, color = p.tinta)
        Text("Word, Excel, PowerPoint, PDF (también escaneados), OpenDocument, RTF, HTML, texto, CSV y fotos o capturas. También leo el texto de las imágenes que vengan dentro de los documentos.",
            color = p.gris, fontSize = 12.sp)
        Separador(8.dp)
        Caja(Modifier.fillMaxWidth(), fondo = p.papel) {
            Column(Modifier.padding(10.dp)) {
                if (vm.archivosNuevos.isEmpty()) {
                    Text("Todavía no agregas documentos.", color = p.gris, fontSize = 13.sp)
                }
                vm.archivosNuevos.toList().forEach { archivo ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("•  ${archivo.nombre}", color = p.tinta, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("✕", color = p.rojo, modifier = Modifier.clickable { vm.archivosNuevos.remove(archivo) }.padding(8.dp))
                    }
                }
            }
        }
        Separador(8.dp)
        BotonPrimario("+ Subir documentos o fotos", { vm.solicitud = Solicitud("crear_docs") }, Modifier.fillMaxWidth())
        vm.errorCrear?.let {
            Separador(8.dp)
            Text(it, color = p.rojo, fontSize = 14.sp)
        }
        Separador(16.dp)
        if (vm.ocupado) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = p.primario, modifier = Modifier.size(26.dp))
                Text("  Leyendo documentos e imágenes…", color = p.gris)
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotonSecundario("Cancelar", { vm.mostrarCrear = false }, Modifier.weight(1f))
                BotonAcento("Crear tema", { vm.crearTema() }, Modifier.weight(1f))
            }
        }
    }
}
