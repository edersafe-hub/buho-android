package com.eder.buho

import org.json.JSONObject

enum class Pantalla(val titulo: String, val icono: String) {
    TEMAS("Mis temas", "temas"),
    CHAT("Conversar", "chat"),
    EXAMEN("Modo examen", "examen"),
    TARJETAS("Tarjetas de repaso", "tarjetas"),
    ENFOQUE("Modo enfoque", "reloj"),
    PLAN("Mi plan", "calendario"),
    PROGRESO("Mi progreso", "grafica"),
    LOGROS("Logros", "trofeo"),
}

data class TemaResumen(
    val id: String,
    val nombre: String,
    val color: String,
    val creado: String,
    val archivos: List<String>,
    val examenes: Int,
    val dominio: Int?,
    val faltan: Int?,
    val ideas: Int,
)

data class DocInfo(val nombre: String, val ideas: Int, val definiciones: Int)

data class EstadoApp(
    val nombre: String? = null,
    val apariencia: String = "Cuaderno",
    val voz: Boolean = false,
    val temaActivo: String? = null,
    val temaNombre: String? = null,
    val temaColor: String? = null,
    val temas: List<TemaResumen> = emptyList(),
    val documentos: List<DocInfo> = emptyList(),
    val colores: List<String> = emptyList(),
    val tiposExamen: List<String> = emptyList(),
)

data class Mensaje(val id: Long, val texto: String, val deUsuario: Boolean, val hora: String)

data class Aviso(val id: Long, val titulo: String, val texto: String)

data class ArchivoElegido(val ruta: String, val nombre: String)

data class Solicitud(val tipo: String, val dato: String? = null)

data class Resultado(
    val titulo: String,
    val subtitulo: String,
    val mensaje: String,
    val errores: List<String>,
    val mejorRacha: Int,
    val confeti: Boolean,
    val reto: Boolean,
)

fun leerEstado(j: JSONObject): EstadoApp = EstadoApp(
    nombre = j.textoONulo("nombre"),
    apariencia = j.optString("apariencia", "Cuaderno"),
    voz = j.optBoolean("voz", false),
    temaActivo = j.textoONulo("tema_activo"),
    temaNombre = j.textoONulo("tema_nombre"),
    temaColor = j.textoONulo("tema_color"),
    temas = j.optJSONArray("temas").objetos().map { t ->
        TemaResumen(
            id = t.getString("id"),
            nombre = t.getString("nombre"),
            color = t.getString("color"),
            creado = t.optString("creado"),
            archivos = t.optJSONArray("archivos").textos(),
            examenes = t.optInt("examenes"),
            dominio = t.enteroONulo("dominio"),
            faltan = t.enteroONulo("faltan"),
            ideas = t.optInt("ideas"),
        )
    },
    documentos = j.optJSONArray("documentos").objetos().map {
        DocInfo(it.getString("nombre"), it.optInt("ideas"), it.optInt("definiciones"))
    },
    colores = j.optJSONArray("colores").textos(),
    tiposExamen = j.optJSONArray("tipos_examen").textos(),
)

const val RETO = "Reto contra el reloj"
