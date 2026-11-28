package com.eder.buho

import android.app.Application
import android.media.RingtoneManager
import android.net.Uri
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class BuhoViewModel(app: Application) : AndroidViewModel(app), TextToSpeech.OnInitListener {

    // ── estado general ────────────────────────────────────────────
    var listo by mutableStateOf(false)
        private set
    var errorInicio by mutableStateOf<String?>(null)
        private set
    var estado by mutableStateOf(EstadoApp())
        private set
    var pantalla by mutableStateOf(Pantalla.CHAT)
        private set
    val mensajes = mutableStateListOf<Mensaje>()
    var escribiendo by mutableStateOf(false)
        private set
    val avisos = mutableStateListOf<Aviso>()
    var animo by mutableStateOf("normal")
        private set
    private var animoBase = "normal"
    private var trabajoAnimo: Job? = null
    var solicitud by mutableStateOf<Solicitud?>(null)
    var ocupado by mutableStateOf(false)
        private set
    private var contador = 0L
    private fun nuevoId(): Long = ++contador

    // ── crear tema ────────────────────────────────────────────────
    var mostrarCrear by mutableStateOf(false)
    var nombreNuevo by mutableStateOf("")
    var colorNuevo by mutableStateOf("#2E7D6B")
    val archivosNuevos = mutableStateListOf<ArchivoElegido>()
    var errorCrear by mutableStateOf<String?>(null)

    // ── voz ───────────────────────────────────────────────────────
    private var tts: TextToSpeech? = null
    private var ttsListo = false

    private val contexto get() = getApplication<Application>()

    init {
        viewModelScope.launch {
            val datos = File(contexto.filesDir, "datos").absolutePath
            val r = llamar("iniciar", datos)
            if (r.has("error")) {
                errorInicio = r.getString("error")
                return@launch
            }
            estado = leerEstado(r)
            val saludo = llamar("saludo_inicial")
            agregarBot(saludo.optString("texto"))
            listo = true
            iaLista = r.optJSONObject("ia")?.optBoolean("lista") ?: false
            prepararTarjetasIa()
            pantalla = if (estado.nombre != null && estado.temas.isEmpty()) Pantalla.TEMAS else Pantalla.CHAT
        }
        try {
            tts = TextToSpeech(contexto, this)
        } catch (_: Exception) {
            tts = null
        }
    }

    override fun onInit(status: Int) {
        val motor = tts ?: return
        if (status == TextToSpeech.SUCCESS) {
            val r = motor.setLanguage(Locale.forLanguageTag("es-MX"))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                motor.setLanguage(Locale.forLanguageTag("es"))
            }
            ttsListo = true
        }
    }

    override fun onCleared() {
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }

    // ── utilidades ────────────────────────────────────────────────
    private suspend fun llamar(funcion: String, vararg argumentos: Any?): JSONObject {
        val r = withContext(Dispatchers.IO) { Motor.llamar(funcion, *argumentos) }
        procesarLogros(r)
        return r
    }

    private fun procesarLogros(r: JSONObject) {
        val lista = r.optJSONArray("logros").objetos()
        if (lista.size == 1) {
            aviso("¡Logro desbloqueado! " + lista[0].optString("nombre"), lista[0].optString("descripcion"))
            animar("sorprendido")
        } else if (lista.size > 1) {
            aviso("¡${lista.size} logros desbloqueados!",
                lista.joinToString(", ") { it.optString("nombre") } + ". Míralos en «Logros».")
            animar("sorprendido")
        }
    }

    fun aviso(titulo: String, texto: String) {
        val nuevo = Aviso(nuevoId(), titulo, texto)
        avisos.add(nuevo)
        while (avisos.size > 3) avisos.removeAt(0)
        viewModelScope.launch {
            delay(4500)
            avisos.remove(nuevo)
        }
    }

    fun quitarAviso(aviso: Aviso) {
        avisos.remove(aviso)
    }

    fun animar(expresion: String, duracion: Long = 2000) {
        trabajoAnimo?.cancel()
        animo = expresion
        trabajoAnimo = viewModelScope.launch {
            delay(duracion)
            animo = animoBase
        }
    }

    private fun hora(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

    private fun agregarBot(texto: String) {
        if (texto.isNotBlank()) mensajes.add(Mensaje(nuevoId(), texto, false, hora()))
    }

    private fun hablar(texto: String) {
        if (!estado.voz || !ttsListo) return
        val limpio = texto.replace(Regex("[«»•★▸→✓✗◐⏱]"), " ").take(600)
        tts?.speak(limpio, TextToSpeech.QUEUE_FLUSH, null, "buho")
    }

    fun escuchar(texto: String) {
        if (!ttsListo) {
            aviso("Voz no disponible", "Instala o activa un motor de voz en los ajustes de Android.")
            return
        }
        val limpio = texto.replace(Regex("[«»•★▸→✓✗◐⏱]"), " ").take(600)
        tts?.speak(limpio, TextToSpeech.QUEUE_FLUSH, null, "buho")
    }

    suspend fun refrescarEstado() {
        val r = llamar("estado")
        if (!r.has("error")) estado = leerEstado(r)
    }

    private fun refrescar() {
        viewModelScope.launch { refrescarEstado() }
    }

    fun irA(destino: Pantalla) {
        pantalla = destino
        when (destino) {
            Pantalla.PLAN -> cargarPlan()
            Pantalla.PROGRESO -> {
                progresoTema = estado.temaActivo ?: ""
                cargarProgreso()
            }
            Pantalla.LOGROS -> cargarLogros()
            Pantalla.TARJETAS -> cargarInfoRepaso()
            Pantalla.ENFOQUE -> cargarVuelos()
            else -> Unit
        }
    }

    // ── conversación ──────────────────────────────────────────────
    fun enviar(texto: String) {
        val t = texto.trim()
        if (t.isEmpty() || !listo) return
        mensajes.add(Mensaje(nuevoId(), t, true, hora()))
        escribiendo = true
        viewModelScope.launch {
            val r = llamar("responder", t)
            delay(350)
            escribiendo = false
            val respuesta = r.optString("texto")
            if (r.has("error")) agregarBot("Ups, algo falló: " + r.getString("error"))
            agregarBot(respuesta)
            hablar(respuesta)
            procesarAccion(r.textoONulo("accion"), r.optJSONObject("datos") ?: JSONObject())
        }
    }

    private suspend fun procesarAccion(accion: String?, datos: JSONObject) {
        if (accion == null) return
        when {
            accion.startsWith("animo:") -> animar(accion.removePrefix("animo:"))
            accion.startsWith("ir:") -> {
                delay(400)
                val destino = when (accion.removePrefix("ir:")) {
                    "temas" -> Pantalla.TEMAS
                    "plan" -> Pantalla.PLAN
                    "progreso" -> Pantalla.PROGRESO
                    "logros" -> Pantalla.LOGROS
                    "enfoque" -> Pantalla.ENFOQUE
                    else -> Pantalla.CHAT
                }
                irA(destino)
            }
            accion == "salir" -> solicitud = Solicitud("salir")
            accion == "ia" -> abrirIa()
            accion in setOf("nombre", "tema_cambiado", "apariencia", "voz") -> refrescarEstado()
            accion == "crear_tema" -> {
                delay(300)
                abrirCrear()
            }
            accion == "importar" -> solicitud = Solicitud("importar")
            accion == "exportar" -> solicitud = Solicitud("exportar_tema", datos.optString("id"))
            accion == "agregar_documentos" -> solicitud = Solicitud("agregar_docs", estado.temaActivo)
            accion == "examen" -> {
                datos.textoONulo("tipo")?.let { cfgTipo = it }
                if (cfgTipo == RETO) cfgTipo = "Mixto"
                datos.textoONulo("dificultad")?.let { cfgDificultad = it }
                datos.enteroONulo("n")?.let { cfgNumero = it }
                delay(400)
                irA(Pantalla.EXAMEN)
                iniciarExamen()
            }
            accion == "reto" -> {
                cfgTipo = RETO
                delay(400)
                irA(Pantalla.EXAMEN)
                iniciarExamen()
            }
            accion == "tarjetas" -> {
                delay(400)
                irA(Pantalla.TARJETAS)
                iniciarTarjetas()
            }
        }
    }

    fun buscarEnTodos(consulta: String) {
        val q = consulta.trim()
        if (q.isEmpty()) return
        mensajes.add(Mensaje(nuevoId(), "Buscar en todos mis temas: $q", true, hora()))
        pantalla = Pantalla.CHAT
        viewModelScope.launch {
            val r = llamar("busqueda_global", q)
            agregarBot(r.optString("texto"))
        }
    }

    fun dictadoRecibido(destino: String, texto: String) {
        if (destino == "abierta") {
            textoRespuesta = (textoRespuesta + " " + texto).trim()
        } else {
            textoChat = (textoChat + " " + texto).trim()
        }
    }

    var textoChat by mutableStateOf("")

    // ── ajustes ───────────────────────────────────────────────────
    fun cambiarApariencia(nombre: String) {
        viewModelScope.launch {
            llamar("set_apariencia", nombre)
            refrescarEstado()
            aviso("Apariencia", "Ahora usas el estilo «$nombre».")
        }
    }

    fun alternarVoz() {
        viewModelScope.launch {
            val nueva = !estado.voz
            llamar("set_voz", nueva)
            refrescarEstado()
            if (nueva) hablar("Listo, ahora leeré mis respuestas en voz alta.")
        }
    }

    // ── temas ─────────────────────────────────────────────────────
    fun abrirCrear() {
        pantalla = Pantalla.TEMAS
        mostrarCrear = true
        nombreNuevo = ""
        archivosNuevos.clear()
        errorCrear = null
        val usados = estado.temas.map { it.color }.toSet()
        colorNuevo = estado.colores.firstOrNull { it !in usados } ?: estado.colores.firstOrNull() ?: "#2E7D6B"
    }

    /** Copia un archivo elegido por el usuario a la caché para que Python lo pueda leer. */
    suspend fun copiarUri(uri: Uri): ArchivoElegido? = withContext(Dispatchers.IO) {
        try {
            val resolver = contexto.contentResolver
            var nombre = "documento"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) nombre = c.getString(0) ?: nombre
            }
            val carpeta = File(contexto.cacheDir, "importados").apply { mkdirs() }
            val destino = File(carpeta, "${System.nanoTime()}_${nombre.replace('/', '_')}")
            resolver.openInputStream(uri)?.use { entrada ->
                destino.outputStream().use { salida -> entrada.copyTo(salida) }
            } ?: return@withContext null
            ArchivoElegido(destino.absolutePath, nombre)
        } catch (_: Exception) {
            null
        }
    }

    private fun jsonArchivos(lista: List<ArchivoElegido>): String {
        val arreglo = JSONArray()
        lista.forEach { arreglo.put(JSONObject().put("ruta", it.ruta).put("nombre", it.nombre)) }
        return arreglo.toString()
    }

    fun documentosParaCrear(uris: List<Uri>) {
        viewModelScope.launch {
            for (uri in uris) {
                val archivo = copiarUri(uri) ?: continue
                if (archivosNuevos.none { it.nombre == archivo.nombre }) archivosNuevos.add(archivo)
            }
        }
    }

    fun crearTema() {
        if (ocupado) return
        viewModelScope.launch {
            ocupado = true
            val r = llamar("crear_tema", nombreNuevo, colorNuevo, jsonArchivos(archivosNuevos.toList()))
            ocupado = false
            if (r.has("error")) {
                errorCrear = r.getString("error")
                return@launch
            }
            estado = leerEstado(r.getJSONObject("estado"))
            mostrarCrear = false
            pantalla = Pantalla.CHAT
            agregarBot(r.optString("mensaje"))
            animar("feliz")
            prepararTarjetasIa()
        }
    }

    fun agregarDocumentos(idTema: String?, uris: List<Uri>) {
        viewModelScope.launch {
            ocupado = true
            val lista = uris.mapNotNull { copiarUri(it) }
            val r = llamar("agregar_documentos", idTema ?: estado.temaActivo ?: "", jsonArchivos(lista))
            ocupado = false
            if (r.has("error")) {
                aviso("Documentos", r.getString("error"))
                return@launch
            }
            estado = leerEstado(r.getJSONObject("estado"))
            agregarBot(r.optString("mensaje"))
            aviso("Documentos", "Tema actualizado.")
            prepararTarjetasIa()
        }
    }

    fun quitarDocumento(nombre: String) {
        viewModelScope.launch {
            val r = llamar("quitar_documento", nombre)
            if (r.has("estado")) estado = leerEstado(r.getJSONObject("estado"))
            aviso("Documentos", r.optString("mensaje", r.optString("error")))
        }
    }

    fun estudiarTema(id: String) {
        viewModelScope.launch {
            if (id != estado.temaActivo) {
                val r = llamar("activar_tema", id)
                if (r.has("estado")) estado = leerEstado(r.getJSONObject("estado"))
                agregarBot(r.optString("mensaje"))
                reiniciarExamenVista()
                cartas.clear()
                prepararTarjetasIa()
            }
            pantalla = Pantalla.CHAT
        }
    }

    fun borrarTema(id: String) {
        viewModelScope.launch {
            val r = llamar("borrar_tema", id)
            if (r.has("estado")) estado = leerEstado(r.getJSONObject("estado"))
            aviso("Mis temas", r.optString("mensaje", r.optString("error")))
        }
    }

    fun cambiarColor(id: String, color: String) {
        viewModelScope.launch {
            val r = llamar("cambiar_color", id, color)
            if (r.has("estado")) estado = leerEstado(r.getJSONObject("estado"))
        }
    }

    fun abrirPlanDe(id: String) {
        viewModelScope.launch {
            if (id != estado.temaActivo) {
                val r = llamar("activar_tema", id)
                if (r.has("estado")) estado = leerEstado(r.getJSONObject("estado"))
            }
            irA(Pantalla.PLAN)
        }
    }

    fun nombreExportacion(id: String): String =
        (estado.temas.firstOrNull { it.id == id }?.nombre ?: "tema")
            .replace(Regex("[\\\\/:*?\"<>|]"), "") + ".buho"

    fun exportarTema(id: String, destino: Uri) {
        viewModelScope.launch {
            val temporal = File(contexto.cacheDir, "exportar.buho")
            val r = llamar("exportar_tema", id, temporal.absolutePath)
            if (r.has("error")) {
                aviso("Exportar", r.getString("error"))
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                try {
                    contexto.contentResolver.openOutputStream(destino)?.use { salida ->
                        temporal.inputStream().use { it.copyTo(salida) }
                    } != null
                } catch (_: Exception) {
                    false
                }
            }
            aviso("Exportar", if (ok) "Tema guardado. Compártelo y ábrelo con «Importar tema»."
                              else "No pude guardar el archivo.")
        }
    }

    fun importarTema(uri: Uri) {
        viewModelScope.launch {
            ocupado = true
            val archivo = copiarUri(uri)
            if (archivo == null) {
                ocupado = false
                aviso("Importar", "No pude abrir el archivo.")
                return@launch
            }
            val r = llamar("importar_tema", archivo.ruta)
            ocupado = false
            if (r.has("error")) {
                aviso("Importar", r.getString("error"))
                return@launch
            }
            estado = leerEstado(r.getJSONObject("estado"))
            pantalla = Pantalla.CHAT
            agregarBot(r.optString("mensaje"))
        }
    }

    // ── examen ────────────────────────────────────────────────────
    var cfgTipo by mutableStateOf("Mixto")
    var cfgDificultad by mutableStateOf("Normal")
    var cfgNumero by mutableStateOf(10)
    var cfgDoc by mutableStateOf("Todo el tema")

    var preguntas by mutableStateOf<List<JSONObject>>(emptyList())
        private set
    var indicePregunta by mutableStateOf(0)
        private set
    var puntos by mutableStateOf(0.0)
        private set
    var racha by mutableStateOf(0)
        private set
    private var mejorRacha = 0
    var respondida by mutableStateOf(false)
        private set
    var calificacion by mutableStateOf<JSONObject?>(null)
        private set
    var respuestaElegida by mutableStateOf<Int?>(null)
        private set
    var textoRespuesta by mutableStateOf("")
    val letras = mutableStateListOf("—", "—", "—", "—")
    var esReto by mutableStateOf(false)
        private set
    var segundos by mutableStateOf(0)
        private set
    var resultado by mutableStateOf<Resultado?>(null)
        private set
    var examenActivo by mutableStateOf(false)
        private set
    private var tiempoDificil = JSONObject()
    private val porTipo = mutableMapOf<String, DoubleArray>()
    private val respuestas = mutableListOf<JSONObject>()
    private val errores = mutableListOf<String>()
    private var cronometro: Job? = null
    private var examenTipo = ""
    private var examenDificultad = ""
    private var examenDoc = ""
    private var examenInicio = ""
    var ultimoExamen: JSONObject? = null
        private set

    val preguntaActual: JSONObject? get() = preguntas.getOrNull(indicePregunta)

    fun reiniciarExamenVista() {
        cronometro?.cancel()
        examenActivo = false
        resultado = null
        preguntas = emptyList()
        segundos = 0
    }

    fun iniciarExamen() {
        if (ocupado) return
        viewModelScope.launch {
            ocupado = true
            val r = llamar("generar_examen", cfgTipo, cfgDificultad, cfgNumero, cfgDoc)
            ocupado = false
            val avisoIa = r.optString("aviso_ia")
            if (avisoIa.isNotEmpty()) aviso("Examen sin IA", avisoIa)
            if (r.has("error")) {
                aviso("Modo examen", r.getString("error"))
                return@launch
            }
            cronometro?.cancel()
            preguntas = r.getJSONArray("preguntas").objetos()
            indicePregunta = 0
            puntos = 0.0
            racha = 0
            mejorRacha = 0
            porTipo.clear()
            respuestas.clear()
            errores.clear()
            resultado = null
            examenActivo = true
            esReto = r.optBoolean("reto")
            tiempoDificil = r.optJSONObject("tiempo_dificil") ?: JSONObject()
            examenTipo = cfgTipo
            examenDificultad = cfgDificultad
            examenDoc = cfgDoc
            examenInicio = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
            prepararPregunta()
            if (esReto) iniciarCronometro(r.optInt("segundos_reto", 120)) { terminarReto() }
        }
    }

    private fun prepararPregunta() {
        respondida = false
        calificacion = null
        respuestaElegida = null
        textoRespuesta = ""
        for (i in 0 until 4) letras[i] = "—"
        if (esReto) return
        val p = preguntaActual ?: return
        if (examenDificultad == "Difícil") {
            iniciarCronometro(tiempoDificil.optInt(p.getString("tipo"), 30)) { contestarActual(agotado = true) }
        } else {
            cronometro?.cancel()
            segundos = 0
        }
    }

    private fun iniciarCronometro(total: Int, alTerminar: () -> Unit) {
        cronometro?.cancel()
        val fin = SystemClock.elapsedRealtime() + total * 1000L
        cronometro = viewModelScope.launch {
            while (true) {
                val restante = ceil((fin - SystemClock.elapsedRealtime()) / 1000.0).toInt()
                segundos = max(restante, 0)
                if (restante <= 0) {
                    alTerminar()
                    break
                }
                delay(250)
            }
        }
    }

    fun contestarOpcion(indice: Int) {
        contestar(JSONObject().put("indice", indice))
    }

    fun contestarActual(agotado: Boolean = false) {
        val p = preguntaActual ?: return
        val respuesta = JSONObject()
        when (p.getString("modo")) {
            "texto", "abierta" -> respuesta.put("texto", textoRespuesta)
            "relacionar" -> respuesta.put("letras", JSONArray(letras.toList()))
        }
        if (agotado) respuesta.put("agotado", true)
        contestar(respuesta)
    }

    private fun contestar(respuesta: JSONObject) {
        if (respondida || !examenActivo) return
        val p = preguntaActual ?: return
        respondida = true
        if (!esReto) {
            cronometro?.cancel()
            segundos = 0
        }
        if (respuesta.has("indice")) respuestaElegida = respuesta.getInt("indice")
        viewModelScope.launch {
            val c = llamar("calificar", p.toString(), respuesta.toString())
            if (c.has("error")) {
                respondida = false
                aviso("Error", c.getString("error"))
                return@launch
            }
            val obtenidos = c.getDouble("puntos")
            puntos += obtenidos
            val acumulado = porTipo.getOrPut(c.getString("tipo_legible")) { doubleArrayOf(0.0, 0.0) }
            acumulado[0] += obtenidos
            acumulado[1] += 1.0
            respuestas.add(
                JSONObject().put("pregunta", p.getString("enunciado")).put("tipo", p.optString("etiqueta"))
                    .put("tu", c.getString("tu")).put("correcta", c.getString("correcta"))
                    .put("puntos", obtenidos)
            )
            if (obtenidos >= 1.0) {
                racha += 1
                mejorRacha = max(mejorRacha, racha)
                animar(if (racha >= 3) "sorprendido" else "feliz", 1500)
                if (racha == 5 || racha == 10) llamar("racha", racha)
            } else {
                racha = 0
                errores.add(p.optString("explicacion"))
                animar("triste", 1500)
            }
            calificacion = c
            if (esReto) {
                delay(if (obtenidos >= 1.0) 700L else 1300L)
                siguienteReto()
            }
        }
    }

    fun siguiente() {
        if (indicePregunta + 1 < preguntas.size) {
            indicePregunta += 1
            prepararPregunta()
        } else {
            terminarExamen()
        }
    }

    private suspend fun siguienteReto() {
        if (!examenActivo || resultado != null) return
        if (indicePregunta + 1 >= preguntas.size) {
            val r = llamar("mas_preguntas_reto", examenDificultad, examenDoc)
            val mas = r.optJSONArray("preguntas").objetos()
            if (mas.isEmpty()) {
                terminarReto()
                return
            }
            preguntas = preguntas + mas
        }
        indicePregunta += 1
        prepararPregunta()
    }

    private fun datosPorTipo(): JSONObject {
        val j = JSONObject()
        porTipo.forEach { (tipo, valores) -> j.put(tipo, JSONArray().put(valores[0]).put(valores[1])) }
        return j
    }

    private fun terminarExamen() {
        cronometro?.cancel()
        segundos = 0
        viewModelScope.launch {
            val total = preguntas.size
            val datos = JSONObject().put("tipo", examenTipo).put("dificultad", examenDificultad)
                .put("material", examenDoc).put("puntos", puntos).put("total", total)
                .put("mejor_racha", mejorRacha).put("por_tipo", datosPorTipo())
            val r = llamar("terminar_examen", datos.toString())
            val porcentaje = r.optDouble("porcentaje", 0.0)
            val mensaje = r.optString("mensaje")
            ultimoExamen = JSONObject().put("tema", r.optString("tema")).put("nombre", r.optString("nombre"))
                .put("tipo", examenTipo).put("dificultad", examenDificultad).put("material", examenDoc)
                .put("fecha", examenInicio).put("puntos", puntos).put("total", total)
                .put("porcentaje", porcentaje).put("respuestas", JSONArray(respuestas.toList()))
            resultado = Resultado(
                titulo = "${formatoPuntos(puntos)} de $total puntos  (${porcentaje.roundToInt()}%)",
                subtitulo = "${examenTipo.uppercase()} · ${examenDificultad.uppercase()}",
                mensaje = mensaje, errores = errores.take(8), mejorRacha = mejorRacha,
                confeti = porcentaje >= 90, reto = false,
            )
            agregarBot("Terminaste el examen «$examenTipo» ($examenDificultad): " +
                "${formatoPuntos(puntos)}/$total (${porcentaje.roundToInt()}%). $mensaje")
            animar(if (porcentaje >= 90) "feliz" else if (porcentaje < 50) "triste" else "normal", 3500)
        }
    }

    private fun terminarReto() {
        if (resultado != null || !examenActivo) return
        cronometro?.cancel()
        segundos = 0
        val aciertos = puntos.toInt()
        val respondidas = respuestas.size
        resultado = Resultado("Calculando…", "", "", emptyList(), mejorRacha, false, true)
        viewModelScope.launch {
            val r = llamar("terminar_reto", aciertos, respondidas, mejorRacha)
            val record = r.optBoolean("record")
            val anterior = r.optInt("anterior")
            ultimoExamen = JSONObject().put("tema", r.optString("tema")).put("nombre", r.optString("nombre"))
                .put("tipo", RETO).put("dificultad", examenDificultad).put("material", examenDoc)
                .put("fecha", examenInicio).put("puntos", aciertos.toDouble())
                .put("total", max(respondidas, 1))
                .put("porcentaje", aciertos * 100.0 / max(respondidas, 1))
                .put("respuestas", JSONArray(respuestas.toList()))
            resultado = Resultado(
                titulo = "$aciertos aciertos de $respondidas respuestas",
                subtitulo = RETO.uppercase(),
                mensaje = if (record) "¡NUEVO RÉCORD! (antes: $anterior)" else "Tu récord en este tema: $anterior",
                errores = emptyList(), mejorRacha = mejorRacha, confeti = record, reto = true,
            )
            agregarBot("Reto terminado: $aciertos aciertos." + if (record) " ¡Nuevo récord!" else "")
            animar(if (record) "sorprendido" else "normal", 3500)
        }
    }

    fun formatoPuntos(valor: Double): String =
        if (valor == valor.toLong().toDouble()) valor.toLong().toString() else String.format(Locale.US, "%.2f", valor).trimEnd('0').trimEnd('.')

    fun exportarPdfExamen(destino: Uri) {
        val datos = ultimoExamen ?: return
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Pdf.examen(contexto, destino, datos) }
            aviso("PDF", if (ok) "Resultado guardado en PDF." else "No pude crear el PDF.")
        }
    }

    // ── tarjetas ──────────────────────────────────────────────────
    var cfgSeleccion by mutableStateOf("Repaso de hoy")
    var cfgDireccion by mutableStateOf("Mixta")
    var cfgDocTarjetas by mutableStateOf("Todo el tema")
    val cartas = mutableStateListOf<JSONObject>()
    var totalCartas by mutableStateOf(0)
        private set
    var sabidas by mutableStateOf(0)
        private set
    var volteada by mutableStateOf(false)
    var mensajeTarjetas by mutableStateOf("Presiona «Empezar» para repasar el tema activo.")
        private set
    var infoRepaso by mutableStateOf("")
        private set

    fun cargarInfoRepaso() {
        viewModelScope.launch {
            val r = llamar("info_repaso")
            infoRepaso = "Hoy: ${r.optInt("pendientes")} para repasar · ${r.optInt("nuevas")} nuevas"
        }
    }

    fun iniciarTarjetas() {
        viewModelScope.launch {
            val r = llamar("mazo", cfgSeleccion, cfgDireccion, cfgDocTarjetas)
            if (r.has("error")) {
                aviso("Tarjetas", r.getString("error"))
                return@launch
            }
            cartas.clear()
            cartas.addAll(r.getJSONArray("cartas").objetos())
            totalCartas = cartas.size
            sabidas = 0
            volteada = false
            mensajeTarjetas = if (cartas.isEmpty())
                "¡Estás al día! No tienes tarjetas pendientes hoy. Elige «Todas» para repasar de más."
            else ""
            cargarInfoRepaso()
        }
    }

    fun calificarTarjeta(laSe: Boolean) {
        if (cartas.isEmpty()) return
        val carta = cartas.removeAt(0)
        volteada = false
        if (laSe) sabidas += 1 else cartas.add(min(cartas.size, (2..4).random()), carta)
        viewModelScope.launch {
            llamar("calificar_tarjeta", carta.getString("clave"), laSe)
            if (cartas.isEmpty()) {
                mensajeTarjetas = "¡Terminaste! Repasaste $totalCartas tarjetas."
                animar("feliz")
                agregarBot("Terminaste tu repaso de $totalCartas tarjetas. ¿Te animas a un «examen»?")
            }
            cargarInfoRepaso()
        }
    }

    // ── modo enfoque ──────────────────────────────────────────────
    var modoEnfoque by mutableStateOf("enfoque")
        private set
    var minVuelo by mutableStateOf(25)
    var minDescanso by mutableStateOf(5)
    var minLargo by mutableStateOf(15)
    var totalSegundos by mutableStateOf(25 * 60)
        private set
    var restanteSegundos by mutableStateOf(25 * 60)
        private set
    var corriendo by mutableStateOf(false)
        private set
    var vuelosSesion by mutableStateOf(0)
        private set
    var vuelosTema by mutableStateOf(0)
        private set
    var avisoEnfoque by mutableStateOf("")
        private set
    private var temporizador: Job? = null

    fun cargarVuelos() {
        viewModelScope.launch { vuelosTema = llamar("vuelos_tema").optInt("vuelos") }
    }

    fun ajustarMinutos(cual: String, cambio: Int) {
        if (corriendo) return
        when (cual) {
            "vuelo" -> minVuelo = (minVuelo + cambio).coerceIn(1, 90)
            "descanso" -> minDescanso = (minDescanso + cambio).coerceIn(1, 30)
            else -> minLargo = (minLargo + cambio).coerceIn(1, 60)
        }
        reiniciarEnfoque()
    }

    fun reiniciarEnfoque() {
        temporizador?.cancel()
        corriendo = false
        val minutos = when (modoEnfoque) {
            "enfoque" -> minVuelo
            "largo" -> minLargo
            else -> minDescanso
        }
        totalSegundos = minutos * 60
        restanteSegundos = totalSegundos
    }

    fun iniciarPausarEnfoque() {
        if (corriendo) {
            temporizador?.cancel()
            corriendo = false
            return
        }
        corriendo = true
        avisoEnfoque = ""
        animoBase = if (modoEnfoque == "enfoque") "normal" else "dormido"
        animo = animoBase
        val fin = SystemClock.elapsedRealtime() + restanteSegundos * 1000L
        temporizador = viewModelScope.launch {
            while (true) {
                val restante = ceil((fin - SystemClock.elapsedRealtime()) / 1000.0).toInt()
                restanteSegundos = max(restante, 0)
                if (restante <= 0) {
                    terminarBloque()
                    break
                }
                delay(250)
            }
        }
    }

    fun terminarBloque() {
        temporizador?.cancel()
        val restante = restanteSegundos
        corriendo = false
        viewModelScope.launch {
            if (modoEnfoque == "enfoque") {
                val minutos = ((totalSegundos - restante) / 60.0).roundToInt()
                val completo = restante <= 0
                val r = llamar("registrar_enfoque", minutos, completo)
                vuelosTema = r.optInt("vuelos_tema", vuelosTema)
                if (completo) vuelosSesion += 1
                val largo = completo && vuelosSesion % 4 == 0
                modoEnfoque = if (largo) "largo" else "descanso"
                avisoEnfoque = if (completo) {
                    "¡Vuelo completado, ${estado.nombre ?: "crack"}! Llevas $vuelosSesion vuelo(s) en esta sesión. " +
                        if (largo) "Te ganaste un descanso largo." else "Descansa en la rama: estírate y toma agua."
                } else "Saltaste el vuelo. Toma un descanso corto y seguimos."
                animoBase = "dormido"
            } else {
                modoEnfoque = "enfoque"
                avisoEnfoque = "Se acabó el descanso. ¡A despegar con el siguiente vuelo!"
                animoBase = "normal"
            }
            animo = animoBase
            reiniciarEnfoque()
            agregarBot(avisoEnfoque)
            hablar(avisoEnfoque)
            alertar()
        }
    }

    private fun alertar() {
        try {
            val vibrador = contexto.getSystemService(Vibrator::class.java)
            vibrador?.vibrate(VibrationEffect.createOneShot(700, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
        try {
            RingtoneManager.getRingtone(contexto, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
        } catch (_: Exception) {
        }
    }

    // ── plan ──────────────────────────────────────────────────────
    var plan by mutableStateOf<JSONObject?>(null)
        private set
    var textoFecha by mutableStateOf("")

    fun cargarPlan() {
        viewModelScope.launch {
            val r = llamar("plan")
            plan = r
            textoFecha = r.textoONulo("fecha") ?: ""
        }
    }

    fun guardarFecha() {
        viewModelScope.launch {
            val r = llamar("guardar_fecha", textoFecha)
            if (r.has("error")) aviso("Mi plan", r.getString("error"))
            else aviso("Plan listo", r.optString("mensaje"))
            cargarPlan()
            refrescarEstado()
        }
    }

    fun quitarFecha() {
        viewModelScope.launch {
            llamar("quitar_fecha")
            cargarPlan()
            refrescarEstado()
        }
    }

    fun alternarHecho(iso: String) {
        viewModelScope.launch {
            llamar("alternar_hecho", iso)
            cargarPlan()
            animar("feliz", 1200)
        }
    }

    // ── progreso y logros ─────────────────────────────────────────
    var progresoTema by mutableStateOf("")
    var progreso by mutableStateOf<JSONObject?>(null)
        private set
    var logros by mutableStateOf<List<JSONObject>>(emptyList())
        private set

    fun cargarProgreso() {
        viewModelScope.launch { progreso = llamar("progreso", progresoTema) }
    }

    fun reiniciarProgreso() {
        viewModelScope.launch {
            llamar("reiniciar_progreso", progresoTema)
            cargarProgreso()
            refrescarEstado()
            aviso("Mi progreso", "Progreso reiniciado.")
        }
    }

    fun cargarLogros() {
        viewModelScope.launch { logros = llamar("logros").optJSONArray("lista").objetos() }
    }

    fun exportarPdfProgreso(destino: Uri) {
        val datos = progreso ?: return
        val titulo = estado.temas.firstOrNull { it.id == progresoTema }?.nombre ?: "Todos los temas"
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { Pdf.progreso(contexto, destino, datos, titulo) }
            aviso("PDF", if (ok) "Reporte guardado en PDF." else "No pude crear el PDF.")
        }
    }

    // ── inteligencia artificial (Groq) ─────────────────────────────
    var mostrarIa by mutableStateOf(false)
    var iaClave by mutableStateOf("")
    var iaActiva by mutableStateOf(true)
    var iaLista by mutableStateOf(false)
        private set
    var iaMensaje by mutableStateOf("")
        private set
    var iaMensajeOk by mutableStateOf(true)
        private set
    var iaProbando by mutableStateOf(false)
        private set
    private var sondeoTarjetas: Job? = null

    fun abrirIa() {
        viewModelScope.launch {
            val clave = llamar("ia_clave")
            val e = llamar("ia_estado")
            iaClave = clave.optString("clave")
            iaActiva = e.optBoolean("activa", true)
            iaLista = e.optBoolean("lista")
            iaMensaje = ""
            mostrarIa = true
        }
    }

    private suspend fun guardarConfigIa() {
        val e = llamar("ia_configurar", iaClave.trim(), iaActiva)
        iaLista = e.optBoolean("lista")
    }

    fun guardarIa() {
        viewModelScope.launch {
            guardarConfigIa()
            mostrarIa = false
            if (iaLista) {
                aviso("IA activada", "Los próximos exámenes y tarjetas los preparará la IA.")
                prepararTarjetasIa()
            } else {
                aviso("IA apagada", "Búho usará su generador propio.")
            }
            cargarInfoRepaso()
        }
    }

    fun probarIa() {
        if (iaProbando) return
        if (iaClave.isBlank()) {
            iaMensaje = "Primero pega tu clave."
            iaMensajeOk = false
            return
        }
        viewModelScope.launch {
            iaProbando = true
            iaMensaje = "Probando conexión con Groq…"
            iaMensajeOk = true
            guardarConfigIa()
            val r = llamar("ia_probar")
            iaProbando = false
            iaMensajeOk = r.optBoolean("ok")
            iaMensaje = r.optString("mensaje", r.optString("error"))
        }
    }

    fun quitarClaveIa() {
        iaClave = ""
        viewModelScope.launch {
            guardarConfigIa()
            iaMensaje = "Clave borrada. Búho usará su generador propio."
            iaMensajeOk = true
        }
    }

    /** Pide en segundo plano las tarjetas con IA del tema activo y avisa cuando estén. */
    fun prepararTarjetasIa() {
        viewModelScope.launch {
            val r = llamar("ia_preparar_tarjetas")
            iaLista = r.optBoolean("lista")
            val enCurso = r.optJSONObject("tarjetas")?.optBoolean("en_curso") ?: false
            if (!enCurso || sondeoTarjetas?.isActive == true) return@launch
            sondeoTarjetas = viewModelScope.launch {
                repeat(80) {
                    delay(3000)
                    val a = llamar("ia_aviso_tarjetas")
                    if (a.optBoolean("listo")) {
                        val hechos = a.optInt("hechos")
                        val error = a.optString("error")
                        if (hechos > 0) {
                            aviso("Tarjetas con IA listas", "La IA preparó las tarjetas de $hechos documento(s).")
                        } else if (error.isNotEmpty()) {
                            aviso("IA no disponible", error)
                        }
                        cargarInfoRepaso()
                        return@launch
                    }
                    if (!a.optBoolean("en_curso")) return@launch
                }
            }
        }
    }
}
