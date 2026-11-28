package com.eder.buho.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Colores de cada estilo de apariencia (los mismos de la versión de escritorio). */
data class Paleta(
    val papel: Color,
    val superficie: Color,
    val tinta: Color,
    val gris: Color,
    val borde: Color,
    val primario: Color,
    val lateral: Color,
    val lateralMedio: Color,
    val primarioSuave: Color,
    val acento: Color,
    val acentoSuave: Color,
    val acentoTexto: Color,
    val rojo: Color,
    val rojoSuave: Color,
    val ok: Color,
    val okSuave: Color,
    val sobrePrimario: Color,
    val sobreAcento: Color,
    val lateralTexto: Color,
    val oscuro: Boolean,
)

fun hex(texto: String): Color = Color(android.graphics.Color.parseColor(texto))

val PALETAS: Map<String, Paleta> = mapOf(
    "Cuaderno" to Paleta(hex("#F5F1E8"), hex("#FFFFFF"), hex("#1F2A37"), hex("#6B7280"), hex("#E4DED1"),
        hex("#2E7D6B"), hex("#1E3D36"), hex("#2A5A4F"), hex("#DCEFE9"), hex("#E9A23B"), hex("#FCEFD9"),
        hex("#A86A12"), hex("#C0392B"), hex("#F8DEDA"), hex("#2E7D32"), hex("#DFF1E0"), hex("#FFFFFF"),
        hex("#1F2A37"), hex("#9FC7BC"), false),
    "Noche" to Paleta(hex("#12161C"), hex("#1C222B"), hex("#E6EDF3"), hex("#8B949E"), hex("#2D3540"),
        hex("#3FA88F"), hex("#0B0F14"), hex("#1A232D"), hex("#1F3A35"), hex("#F0B44C"), hex("#3A3020"),
        hex("#F0C77A"), hex("#F07167"), hex("#3D2326"), hex("#5CC97B"), hex("#1E3626"), hex("#FFFFFF"),
        hex("#12161C"), hex("#7D8B99"), true),
    "Océano" to Paleta(hex("#EEF4F8"), hex("#FFFFFF"), hex("#1B2B3A"), hex("#5F7080"), hex("#D3E0EA"),
        hex("#1F6FB2"), hex("#123A5C"), hex("#1C4E78"), hex("#DCEBF7"), hex("#22B3A6"), hex("#D9F3F0"),
        hex("#137A70"), hex("#C0392B"), hex("#F8DEDA"), hex("#2E7D32"), hex("#DFF1E0"), hex("#FFFFFF"),
        hex("#FFFFFF"), hex("#93B8D6"), false),
    "Atardecer" to Paleta(hex("#FFF5EE"), hex("#FFFFFF"), hex("#3A2328"), hex("#86676B"), hex("#F1DCD2"),
        hex("#D35D47"), hex("#4A2330"), hex("#6B3443"), hex("#FBE3DC"), hex("#F4A259"), hex("#FDEBD8"),
        hex("#B5651D"), hex("#B02E3A"), hex("#F7D9DC"), hex("#3E8E41"), hex("#E0F1E0"), hex("#FFFFFF"),
        hex("#3A2328"), hex("#D9A4AE"), false),
    "Lavanda" to Paleta(hex("#F6F3FB"), hex("#FFFFFF"), hex("#2A2340"), hex("#6E6886"), hex("#E3DDF0"),
        hex("#6C4AB6"), hex("#2B1F4D"), hex("#3E2E6B"), hex("#EAE3F8"), hex("#E86A92"), hex("#FBE1EA"),
        hex("#B03A62"), hex("#C0392B"), hex("#F8DEDA"), hex("#2E7D32"), hex("#DFF1E0"), hex("#FFFFFF"),
        hex("#FFFFFF"), hex("#B3A4DA"), false),
    "Grafito" to Paleta(hex("#1E1F22"), hex("#2A2C30"), hex("#ECECEC"), hex("#9A9DA3"), hex("#3A3D42"),
        hex("#8BC34A"), hex("#141517"), hex("#26282C"), hex("#2F3A24"), hex("#FFB74D"), hex("#3D3322"),
        hex("#FFCC80"), hex("#EF6F6C"), hex("#432A2A"), hex("#81C784"), hex("#25372A"), hex("#141517"),
        hex("#1E1F22"), hex("#8E9196"), true),
)

val LocalPaleta = staticCompositionLocalOf { PALETAS.getValue("Cuaderno") }

@Composable
fun BuhoTema(nombre: String, contenido: @Composable () -> Unit) {
    val p = PALETAS[nombre] ?: PALETAS.getValue("Cuaderno")
    val esquema = if (p.oscuro) {
        darkColorScheme(
            primary = p.primario, onPrimary = p.sobrePrimario,
            primaryContainer = p.primarioSuave, onPrimaryContainer = p.tinta,
            secondary = p.acento, onSecondary = p.sobreAcento,
            secondaryContainer = p.primarioSuave, onSecondaryContainer = p.tinta,
            tertiary = p.acento, onTertiary = p.sobreAcento,
            background = p.papel, onBackground = p.tinta,
            surface = p.superficie, onSurface = p.tinta,
            surfaceVariant = p.papel, onSurfaceVariant = p.gris,
            surfaceTint = p.superficie, outline = p.borde, outlineVariant = p.borde,
            error = p.rojo, onError = Color.White,
            surfaceBright = p.superficie, surfaceDim = p.papel,
            surfaceContainer = p.superficie, surfaceContainerHigh = p.superficie,
            surfaceContainerHighest = p.superficie, surfaceContainerLow = p.superficie,
            surfaceContainerLowest = p.superficie,
        )
    } else {
        lightColorScheme(
            primary = p.primario, onPrimary = p.sobrePrimario,
            primaryContainer = p.primarioSuave, onPrimaryContainer = p.tinta,
            secondary = p.acento, onSecondary = p.sobreAcento,
            secondaryContainer = p.primarioSuave, onSecondaryContainer = p.tinta,
            tertiary = p.acento, onTertiary = p.sobreAcento,
            background = p.papel, onBackground = p.tinta,
            surface = p.superficie, onSurface = p.tinta,
            surfaceVariant = p.papel, onSurfaceVariant = p.gris,
            surfaceTint = p.superficie, outline = p.borde, outlineVariant = p.borde,
            error = p.rojo, onError = Color.White,
            surfaceBright = p.superficie, surfaceDim = p.papel,
            surfaceContainer = p.superficie, surfaceContainerHigh = p.superficie,
            surfaceContainerHighest = p.superficie, surfaceContainerLow = p.superficie,
            surfaceContainerLowest = p.superficie,
        )
    }
    CompositionLocalProvider(LocalPaleta provides p) {
        MaterialTheme(colorScheme = esquema, content = contenido)
    }
}
