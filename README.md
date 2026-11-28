# Búho para Android

Versión nativa en Kotlin (Jetpack Compose + Material 3) del asistente de estudio Búho.
El motor de estudio es el mismo de la versión de PC: corre en Python dentro de la app
mediante Chaquopy, junto con el `agente_base.py` original sin modificar.

## Compatibilidad
- Android 8.0 (API 26) en adelante, compilado y probado contra Android 15/16 (API 36).
- Sin servicios de pago ni IA externa: todo funciona sin internet.
- OCR con ML Kit (modelo incluido en la app): lee texto en fotos, imágenes dentro de
  Word, PowerPoint y Excel, y PDF escaneados.

## Cómo abrirlo y generar el APK
1. Abre Android Studio (Ladybug o más reciente) → **Open** → elige la carpeta `BuhoAndroid`.
2. Espera a que termine la sincronización de Gradle (la primera vez descarga
   Gradle 8.11.1, el plugin de Android, Chaquopy y Python 3.12; tarda unos minutos).
3. Si Android Studio sugiere actualizar AGP o Chaquopy, acepta la actualización.
4. Conecta tu teléfono con depuración USB o usa un emulador y presiona **Run ▶**.
5. Para un APK instalable: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.

## Estructura
- `app/src/main/python/` — `agente_base.py` (intacto), `nucleo.py` (lectores, generador
  de exámenes, repaso espaciado), `motor.py` (API que usa la interfaz) y `pypdf/`.
- `app/src/main/java/com/eder/buho/` — ViewModel, puente con Python (`Motor.kt`),
  OCR (`Ocr.kt`), reportes PDF (`Pdf.kt`) y las pantallas en `ui/`.

## Notas
- El primer arranque es más lento porque se prepara Python dentro del teléfono.
- Funciones: temas con documentos, chat, exámenes (mixto, opción múltiple, V/F,
  completar, abiertas, relacionar, reto contra el reloj), tarjetas con repaso espaciado,
  Modo enfoque (vuelos), plan de estudio, Mi progreso con gráficas, logros, voz,
  exportar/importar temas (.buho) y reportes en PDF.
- Los archivos `.buho` exportados desde la versión de PC se pueden importar aquí.
