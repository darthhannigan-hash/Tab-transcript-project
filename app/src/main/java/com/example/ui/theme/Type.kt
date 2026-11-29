package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val SpaceGroteskFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Medium),
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaSansFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

val ShareTechMonoFamily = FontFamily(
    Font(R.font.share_tech_mono, FontWeight.Normal),
    Font(R.font.share_tech_mono, FontWeight.Medium),
    Font(R.font.share_tech_mono, FontWeight.SemiBold),
    Font(R.font.share_tech_mono, FontWeight.Bold)
)

fun buildTypography(themeId: AppThemeId): Typography {
    val palette = paletteForTheme(themeId)
    val useMatrixFont = themeId == AppThemeId.BURKE
    val displayFont = if (useMatrixFont) ShareTechMonoFamily else SpaceGroteskFamily
    val bodyFont = if (useMatrixFont) ShareTechMonoFamily else PlusJakartaSansFamily
    val monoFont = if (useMatrixFont) ShareTechMonoFamily else JetBrainsMonoFamily

    val brush = palette.textBrush
    val shadow = palette.textShadow
    val heavyWeight = themeId == AppThemeId.STEVE || themeId == AppThemeId.JIM

    fun styled(
        base: TextStyle,
        fontFamily: FontFamily,
        baseWeight: FontWeight
    ): TextStyle {
        val resolvedWeight = if (heavyWeight && baseWeight.weight < FontWeight.Bold.weight) {
            FontWeight.SemiBold
        } else {
            baseWeight
        }
        return if (brush != null) {
            base.copy(
                fontFamily = fontFamily,
                fontWeight = resolvedWeight,
                brush = brush,
                shadow = shadow
            )
        } else {
            base.copy(
                fontFamily = fontFamily,
                fontWeight = resolvedWeight,
                shadow = shadow
            )
        }
    }

    return Typography(
        displaySmall = styled(
            TextStyle(fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
            displayFont,
            FontWeight.Bold
        ),
        headlineMedium = styled(
            TextStyle(fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.25).sp),
            displayFont,
            FontWeight.Bold
        ),
        headlineSmall = styled(
            TextStyle(fontSize = 20.sp, lineHeight = 26.sp),
            displayFont,
            FontWeight.SemiBold
        ),
        titleLarge = styled(
            TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
            displayFont,
            FontWeight.SemiBold
        ),
        titleMedium = styled(
            TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
            bodyFont,
            FontWeight.SemiBold
        ),
        titleSmall = styled(
            TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodyFont,
            FontWeight.Medium
        ),
        bodyLarge = styled(
            TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
            bodyFont,
            FontWeight.Normal
        ),
        bodyMedium = styled(
            TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
            bodyFont,
            FontWeight.Normal
        ),
        bodySmall = styled(
            TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
            bodyFont,
            FontWeight.Normal
        ),
        labelLarge = styled(
            TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
            bodyFont,
            FontWeight.SemiBold
        ),
        labelMedium = styled(
            TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
            monoFont,
            FontWeight.Medium
        ),
        labelSmall = styled(
            TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
            monoFont,
            FontWeight.Normal
        )
    )
}
