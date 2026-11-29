package com.example.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode

enum class AppThemeId(
    val displayName: String,
    val tagline: String,
    val previewBg: Color,
    val previewAccent: Color
) {
    STUDIO(
        displayName = "Studio",
        tagline = "Obsidian & Amber",
        previewBg = Color(0xFF0E0D0C),
        previewAccent = Color(0xFFF59E0B)
    ),
    BURKE(
        displayName = "Burke",
        tagline = "Matrix Green",
        previewBg = Color(0xFF000000),
        previewAccent = Color(0xFF00FF41)
    ),
    JIM(
        displayName = "Jim",
        tagline = "Yellow & Red Streak",
        previewBg = Color(0xFF000000),
        previewAccent = Color(0xFFFFEA00)
    ),
    STEVE(
        displayName = "Steve",
        tagline = "Light Purple & Baby Blue",
        previewBg = Color(0xFFDFC8FF),
        previewAccent = Color(0xFF8FD8FF)
    ),
    JOSH(
        displayName = "Josh",
        tagline = "Black & Neon Pink",
        previewBg = Color(0xFF000000),
        previewAccent = Color(0xFFFF2A9D)
    );

    companion object {
        fun fromStoredName(name: String?): AppThemeId {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STUDIO
        }
    }
}

data class FretForgePalette(
    val themeId: AppThemeId,
    val isDarkSurface: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceConsole: Color,
    val surfaceHighest: Color,
    val primary: Color,
    val primaryLight: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
    val secondary: Color,
    val secondaryContainer: Color,
    val tertiary: Color,
    val tertiaryContainer: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val outline: Color,
    val fretboardWood: Color,
    val textBrush: Brush? = null,
    val textShadow: Shadow? = null
) {
    /**
     * Resolves foreground text color:
     * When [textBrush] is active (e.g., Jim's yellow-and-red diagonal streaked font),
     * returns [Color.Unspecified] so Compose Text renders with [TextStyle.brush].
     */
    fun ink(fallback: Color = inkPrimary): Color {
        return if (textBrush != null) Color.Unspecified else fallback
    }
}

val JimDiagonalStreakBrush: Brush = Brush.linearGradient(
    colors = listOf(
        Color(0xFFFFEA00),
        Color(0xFFFF1E1E),
        Color(0xFFFFEA00),
        Color(0xFFFF1E1E),
        Color(0xFFFFEA00),
        Color(0xFFFF1E1E)
    ),
    start = Offset(0f, 0f),
    end = Offset(84f, 84f),
    tileMode = TileMode.Repeated
)

val SteveBlackBorderShadow = Shadow(
    color = Color.Black,
    offset = Offset(0f, 0f),
    blurRadius = 4.5f
)

fun paletteForTheme(themeId: AppThemeId): FretForgePalette {
    return when (themeId) {
        AppThemeId.STUDIO -> FretForgePalette(
            themeId = AppThemeId.STUDIO,
            isDarkSurface = true,
            bg = Color(0xFF0E0D0C),
            surface = Color(0xFF171614),
            surfaceElevated = Color(0xFF211F1C),
            surfaceConsole = Color(0xFF2B2824),
            surfaceHighest = Color(0xFF35312C),
            primary = Color(0xFFF59E0B),
            primaryLight = Color(0xFFFBBF24),
            primaryContainer = Color(0xFF452B06),
            onPrimary = Color(0xFF1A1102),
            secondary = Color(0xFFFB923C),
            secondaryContainer = Color(0xFF431D08),
            tertiary = Color(0xFF34D399),
            tertiaryContainer = Color(0xFF0A3325),
            error = Color(0xFFFB7185),
            errorContainer = Color(0xFF4C111E),
            onErrorContainer = Color(0xFFFB7185),
            inkPrimary = Color(0xFFF5F2EC),
            inkSecondary = Color(0xFFA8A29E),
            inkMuted = Color(0xFF78716C),
            outline = Color(0xFF33302B),
            fretboardWood = Color(0xFF1A1511)
        )

        AppThemeId.BURKE -> FretForgePalette(
            themeId = AppThemeId.BURKE,
            isDarkSurface = true,
            bg = Color(0xFF000000),
            surface = Color(0xFF050D06),
            surfaceElevated = Color(0xFF0A1A0C),
            surfaceConsole = Color(0xFF0F2612),
            surfaceHighest = Color(0xFF15361A),
            primary = Color(0xFF00FF41),
            primaryLight = Color(0xFF69FF94),
            primaryContainer = Color(0xFF00380E),
            onPrimary = Color(0xFF001404),
            secondary = Color(0xFF00E676),
            secondaryContainer = Color(0xFF043018),
            tertiary = Color(0xFF39FF14),
            tertiaryContainer = Color(0xFF072B08),
            error = Color(0xFFFF4D6D),
            errorContainer = Color(0xFF3D0A15),
            onErrorContainer = Color(0xFFFF6B86),
            inkPrimary = Color(0xFF00FF41),
            inkSecondary = Color(0xFF00C834),
            inkMuted = Color(0xFF0E8F2C),
            outline = Color(0xFF124B1D),
            fretboardWood = Color(0xFF040B05)
        )

        AppThemeId.JOSH -> FretForgePalette(
            themeId = AppThemeId.JOSH,
            isDarkSurface = true,
            bg = Color(0xFF000000),
            surface = Color(0xFF0C040A),
            surfaceElevated = Color(0xFF170713),
            surfaceConsole = Color(0xFF240C1E),
            surfaceHighest = Color(0xFF33112B),
            primary = Color(0xFFFF2A9D),
            primaryLight = Color(0xFFFF72BF),
            primaryContainer = Color(0xFF4A062B),
            onPrimary = Color(0xFF14000B),
            secondary = Color(0xFFFF5EC4),
            secondaryContainer = Color(0xFF3D0C2C),
            tertiary = Color(0xFFFF85C8),
            tertiaryContainer = Color(0xFF380923),
            error = Color(0xFFFF4D6D),
            errorContainer = Color(0xFF450B1A),
            onErrorContainer = Color(0xFFFF758F),
            inkPrimary = Color(0xFFFF38A4),
            inkSecondary = Color(0xFFD92B8A),
            inkMuted = Color(0xFF942060),
            outline = Color(0xFF4D1335),
            fretboardWood = Color(0xFF12040E)
        )

        AppThemeId.STEVE -> FretForgePalette(
            themeId = AppThemeId.STEVE,
            isDarkSurface = false,
            bg = Color(0xFFDFC8FF),
            surface = Color(0xFFD3B4FF),
            surfaceElevated = Color(0xFFC49CFF),
            surfaceConsole = Color(0xFFB586FF),
            surfaceHighest = Color(0xFFA46EFF),
            primary = Color(0xFF2D1259),
            primaryLight = Color(0xFF8FD8FF),
            primaryContainer = Color(0xFF3D1A75),
            onPrimary = Color(0xFF8FD8FF),
            secondary = Color(0xFF4A208C),
            secondaryContainer = Color(0xFF5628A1),
            tertiary = Color(0xFF8FD8FF),
            tertiaryContainer = Color(0xFF331863),
            error = Color(0xFF9B1B4D),
            errorContainer = Color(0xFF4A1030),
            onErrorContainer = Color(0xFF8FD8FF),
            inkPrimary = Color(0xFF8FD8FF),
            inkSecondary = Color(0xFFA6E1FF),
            inkMuted = Color(0xFFBCEBFF),
            outline = Color(0xFF301659),
            fretboardWood = Color(0xFF29144D),
            textShadow = SteveBlackBorderShadow
        )

        AppThemeId.JIM -> FretForgePalette(
            themeId = AppThemeId.JIM,
            isDarkSurface = true,
            bg = Color(0xFF000000),
            surface = Color(0xFF0E0500),
            surfaceElevated = Color(0xFF1A0900),
            surfaceConsole = Color(0xFF290F00),
            surfaceHighest = Color(0xFF3B1600),
            primary = Color(0xFF300800),
            primaryLight = Color(0xFFFFEA00),
            primaryContainer = Color(0xFF3B0E00),
            onPrimary = Color(0xFFFFEA00),
            secondary = Color(0xFFFF2A00),
            secondaryContainer = Color(0xFF3D0C00),
            tertiary = Color(0xFFFFD600),
            tertiaryContainer = Color(0xFF2E1A00),
            error = Color(0xFFFF3333),
            errorContainer = Color(0xFF400606),
            onErrorContainer = Color(0xFFFFEA00),
            inkPrimary = Color(0xFFFFEA00),
            inkSecondary = Color(0xFFFF9100),
            inkMuted = Color(0xFFD95B00),
            outline = Color(0xFF571E00),
            fretboardWood = Color(0xFF140600),
            textBrush = JimDiagonalStreakBrush
        )
    }
}
