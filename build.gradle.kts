// Archivo de nivel superior: versiones de los plugins.
// Configurado para Android 15 y 16 (compileSdk/targetSdk 36), igual que la última versión de Luna.
plugins {
    id("com.android.application") version "8.9.1" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
    // Chaquopy: ejecuta Python (el código base y el motor de Búho) dentro de la app
    id("com.chaquo.python") version "16.1.0" apply false
}
