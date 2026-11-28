package com.eder.buho

import com.chaquo.python.PyObject
import com.chaquo.python.Python
import org.json.JSONArray
import org.json.JSONObject

/**
 * Puente con el motor de Búho escrito en Python (motor.py).
 * Cada función de Python devuelve un JSON en texto.
 */
object Motor {
    private val modulo: PyObject by lazy { Python.getInstance().getModule("motor") }

    @Synchronized
    fun llamar(funcion: String, vararg argumentos: Any?): JSONObject {
        return try {
            val resultado = modulo.callAttr(funcion, *argumentos)
            JSONObject(resultado.toString())
        } catch (error: Throwable) {
            JSONObject().put("error", error.message ?: error.toString())
        }
    }
}

fun JSONArray?.objetos(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

fun JSONArray?.textos(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

fun JSONObject.textoONulo(clave: String): String? =
    if (isNull(clave)) null else getString(clave)

fun JSONObject.enteroONulo(clave: String): Int? =
    if (isNull(clave)) null else getInt(clave)

fun JSONObject.decimalONulo(clave: String): Double? =
    if (isNull(clave)) null else getDouble(clave)
