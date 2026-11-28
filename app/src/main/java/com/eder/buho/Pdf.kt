package com.eder.buho

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Reportes en PDF hechos con la API nativa de Android (PdfDocument). */
object Pdf {
    private const val ANCHO = 612          // carta, en puntos
    private const val ALTO = 792
    private const val MARGEN = 50f

    private class Escritor(private val documento: PdfDocument) {
        private var numero = 0
        private var pagina: PdfDocument.Page? = null
        private lateinit var lienzo: Canvas
        var y = MARGEN

        init {
            nuevaPagina()
        }

        fun nuevaPagina() {
            pagina?.let { documento.finishPage(it) }
            numero += 1
            pagina = documento.startPage(PdfDocument.PageInfo.Builder(ANCHO, ALTO, numero).create())
            lienzo = pagina!!.canvas
            y = MARGEN
            val pie = Paint().apply { color = Color.GRAY; textSize = 9f }
            lienzo.drawText("Búho · Agente inteligente de apoyo al estudio    —    página $numero", MARGEN, ALTO - 25f, pie)
        }

        fun texto(contenido: String, tamano: Float = 11f, negrita: Boolean = false, color: Int = Color.BLACK,
                  sangria: Float = 0f, espacio: Float = 6f) {
            val pintura = TextPaint().apply {
                isAntiAlias = true
                textSize = tamano
                this.color = color
                typeface = if (negrita) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            val ancho = (ANCHO - 2 * MARGEN - sangria).toInt()
            val diseno = StaticLayout.Builder.obtain(contenido, 0, contenido.length, pintura, ancho)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
            if (y + diseno.height > ALTO - 50f) nuevaPagina()
            lienzo.save()
            lienzo.translate(MARGEN + sangria, y)
            diseno.draw(lienzo)
            lienzo.restore()
            y += diseno.height + espacio
        }

        fun linea() {
            if (y > ALTO - 60f) nuevaPagina()
            val p = Paint().apply { color = Color.rgb(200, 194, 180); strokeWidth = 1f }
            lienzo.drawLine(MARGEN, y, ANCHO - MARGEN, y, p)
            y += 8f
        }

        fun cerrar() {
            pagina?.let { documento.finishPage(it) }
            pagina = null
        }
    }

    private fun guardar(context: Context, destino: Uri, escribir: (Escritor) -> Unit): Boolean {
        val documento = PdfDocument()
        return try {
            val escritor = Escritor(documento)
            escribir(escritor)
            escritor.cerrar()
            context.contentResolver.openOutputStream(destino)?.use { documento.writeTo(it) } != null
        } catch (_: Exception) {
            false
        } finally {
            documento.close()
        }
    }

    private val VERDE = Color.rgb(30, 61, 54)

    fun examen(context: Context, destino: Uri, d: JSONObject): Boolean = guardar(context, destino) { e ->
        e.texto("Resultado de examen · Búho", 20f, true, VERDE, espacio = 4f)
        e.texto(d.optString("fecha"), 10f, color = Color.GRAY, espacio = 14f)
        e.texto("Estudiante: ${d.optString("nombre")}")
        e.texto("Tema: ${d.optString("tema")}   ·   Documento: ${d.optString("material")}")
        e.texto("Tipo: ${d.optString("tipo")}   ·   Dificultad: ${d.optString("dificultad")}")
        val puntos = d.optDouble("puntos")
        val textoPuntos = if (puntos == puntos.toLong().toDouble()) puntos.toLong().toString() else "%.2f".format(Locale.US, puntos)
        e.texto("Calificación: $textoPuntos de ${d.optInt("total")} (${Math.round(d.optDouble("porcentaje"))}%)",
            13f, true, espacio = 14f)
        e.texto("Detalle de respuestas", 14f, true, VERDE, espacio = 8f)
        val respuestas = d.optJSONArray("respuestas").objetos()
        respuestas.forEachIndexed { i, r ->
            e.linea()
            e.texto("${i + 1}. [${r.optString("tipo")}]  ${r.optString("pregunta")}", 11f, true, espacio = 3f)
            e.texto("Tu respuesta: ${r.optString("tu")}", 10f, sangria = 14f, espacio = 2f)
            e.texto("Respuesta correcta: ${r.optString("correcta")}", 10f, sangria = 14f, espacio = 2f)
            val p = r.optDouble("puntos")
            e.texto("Puntos: ${if (p == p.toLong().toDouble()) p.toLong().toString() else p.toString()}",
                10f, true, if (p >= 1.0) Color.rgb(46, 125, 50) else Color.rgb(192, 57, 43), sangria = 14f)
        }
    }

    fun progreso(context: Context, destino: Uri, d: JSONObject, titulo: String): Boolean = guardar(context, destino) { e ->
        e.texto("Reporte de progreso · Búho", 20f, true, VERDE, espacio = 4f)
        e.texto(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date()), 10f,
            color = Color.GRAY, espacio = 14f)
        e.texto("Estudiante: ${d.optString("nombre")}")
        e.texto("Vista: $titulo")
        val s = d.optJSONObject("stats") ?: JSONObject()
        e.texto("Días seguidos estudiando: ${s.optInt("dias")}   ·   Logros: ${d.optInt("logros_ganados")} de ${d.optInt("logros_total")}",
            espacio = 14f)
        e.texto("Resumen por tema", 14f, true, VERDE, espacio = 8f)
        d.optJSONArray("resumen_temas").objetos().forEach { t ->
            e.linea()
            e.texto(t.optString("nombre"), 12f, true, espacio = 3f)
            val promedio = if (t.isNull("promedio")) "—" else "${t.optInt("promedio")}%"
            e.texto("Documentos: ${t.optInt("documentos")}   ·   Exámenes: ${t.optInt("examenes")}   ·   Promedio: $promedio",
                10f, sangria = 14f, espacio = 2f)
            e.texto("Vuelos de enfoque: ${t.optInt("vuelos")} (${t.optInt("minutos")} min)   ·   Tarjetas dominadas: ${t.optInt("tarjetas")}   ·   Récord del reto: ${t.optInt("record")}",
                10f, sangria = 14f)
        }
        val historial = d.optJSONArray("historial").objetos()
        if (historial.isNotEmpty()) {
            e.texto("Últimos exámenes", 14f, true, VERDE, espacio = 8f)
            historial.forEach { q ->
                e.texto("${q.optString("fecha")}   ·   ${q.optString("tipo")} (${q.optString("dificultad")})   ·   " +
                    "${q.optString("puntos")}   ·   ${q.optInt("porcentaje")}%", 10f, espacio = 3f)
            }
        }
    }
}
