package com.eder.buho

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Reconocimiento de texto en imágenes con ML Kit (gratuito y sin internet).
 * Lo llama el motor de Python (nucleo.py) mediante Chaquopy:
 *   jclass('com.eder.buho.Ocr').reconocer(bytes)
 * Se ejecuta siempre en un hilo secundario, nunca en el hilo principal.
 */
object Ocr {
    private val reconocedor by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    @JvmStatic
    fun reconocer(datos: ByteArray): String {
        val opciones = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val imagen = BitmapFactory.decodeByteArray(datos, 0, datos.size, opciones) ?: return ""
        return reconocerImagen(imagen)
    }

    @JvmStatic
    fun reconocerImagen(original: Bitmap): String {
        if (original.width < 80 || original.height < 30) return ""      // íconos y adornos
        val imagen = ajustarTamano(original)
        return try {
            val resultado = Tasks.await(reconocedor.process(InputImage.fromBitmap(imagen, 0)), 40, TimeUnit.SECONDS)
            resultado.textBlocks.joinToString("\n\n") { bloque -> bloque.lines.joinToString("\n") { it.text } }
        } catch (_: Exception) {
            ""
        }
    }

    /** Convierte una página de un PDF escaneado en imagen y la lee. */
    @JvmStatic
    fun paginaPdf(ruta: String, indice: Int): String {
        return try {
            ParcelFileDescriptor.open(File(ruta), ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { lector ->
                    if (indice < 0 || indice >= lector.pageCount) return ""
                    lector.openPage(indice).use { pagina ->
                        val escala = (2000f / maxOf(pagina.width, pagina.height)).coerceIn(1f, 3f)
                        val ancho = (pagina.width * escala).toInt()
                        val alto = (pagina.height * escala).toInt()
                        val imagen = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
                        imagen.eraseColor(Color.WHITE)
                        pagina.render(imagen, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        reconocerImagen(imagen)
                    }
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    /** Agranda imágenes chicas y reduce las enormes para un mejor reconocimiento. */
    private fun ajustarTamano(imagen: Bitmap): Bitmap {
        val mayor = maxOf(imagen.width, imagen.height)
        val factor = when {
            mayor < 1000 -> 2f
            mayor > 3000 -> 3000f / mayor
            else -> 1f
        }
        if (factor == 1f) return imagen
        return Bitmap.createScaledBitmap(imagen, (imagen.width * factor).toInt(), (imagen.height * factor).toInt(), true)
    }
}
