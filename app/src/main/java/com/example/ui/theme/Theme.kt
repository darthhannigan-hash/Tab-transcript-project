package com.example.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val LocalFretForgePalette = staticCompositionLocalOf { paletteForTheme(AppThemeId.STUDIO) }

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FretForgeTheme(
    themeId: AppThemeId = AppThemeId.STUDIO,
    content: @Composable () -> Unit
) {
    val palette = paletteForTheme(themeId)
    val colorScheme = if (palette.isDarkSurface) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.primaryLight,
            secondary = palette.secondary,
            onSecondary = palette.onPrimary,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.secondary,
            tertiary = palette.tertiary,
            onTertiary = palette.onPrimary,
            tertiaryContainer = palette.tertiaryContainer,
            onTertiaryContainer = palette.tertiary,
            background = palette.bg,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.inkSecondary,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surfaceElevated,
            surfaceContainerHigh = palette.surfaceConsole,
            surfaceContainerHighest = palette.surfaceHighest,
            outline = palette.outline,
            outlineVariant = palette.inkMuted,
            error = palette.error,
            onError = palette.onPrimary,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.primaryLight,
            secondary = palette.secondary,
            onSecondary = palette.onPrimary,
            secondaryContainer = palette.secondaryContainer,
            onSecondaryContainer = palette.inkPrimary,
            tertiary = palette.tertiary,
            onTertiary = palette.primary,
            tertiaryContainer = palette.tertiaryContainer,
            onTertiaryContainer = palette.tertiary,
            background = palette.bg,
            onBackground = palette.inkPrimary,
            surface = palette.surface,
            onSurface = palette.inkPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.inkSecondary,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surfaceElevated,
            surfaceContainerHigh = palette.surfaceConsole,
            surfaceContainerHighest = palette.surfaceHighest,
            outline = palette.outline,
            outlineVariant = palette.inkMuted,
            error = palette.error,
            onError = palette.inkPrimary,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.onErrorContainer
        )
    }

    CompositionLocalProvider(LocalFretForgePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildTypography(themeId),
            shapes = StudioShapes,
            content = content
        )
    }
}

@Composable
fun ThemeSelectorBar(
    selectedTheme: AppThemeId,
    onSelectTheme: (AppThemeId) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalFretForgePalette.current
    Surface(
        color = p.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, p.outline, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = null,
                        tint = p.primaryLight,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "UI THEME",
                        style = MaterialTheme.typography.labelSmall,
                        color = p.ink(p.primaryLight)
                    )
                }
                Text(
                    text = "${selectedTheme.displayName} • ${selectedTheme.tagline}",
                    style = MaterialTheme.typography.labelSmall,
                    color = p.ink(p.inkSecondary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppThemeId.entries.forEach { theme ->
                    val isSelected = theme == selectedTheme
                    val chipPalette = paletteForTheme(theme)
                    Surface(
                        color = chipPalette.bg,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) p.primaryLight else p.outline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectTheme(theme) }
                            .testTag("theme_chip_${theme.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(theme.previewAccent)
                            )
                            val previewTextStyle = if (chipPalette.textBrush != null) {
                                MaterialTheme.typography.labelMedium.copy(
                                    brush = chipPalette.textBrush,
                                    fontWeight = FontWeight.Bold
                                )
                            } else {
                                TextStyle(
                                    fontFamily = if (theme == AppThemeId.BURKE) ShareTechMonoFamily else MaterialTheme.typography.labelMedium.fontFamily,
                                    fontSize = MaterialTheme.typography.labelMedium.fontSize,
                                    fontWeight = FontWeight.Bold,
                                    shadow = chipPalette.textShadow
                                )
                            }
                            Text(
                                text = theme.displayName,
                                style = previewTextStyle,
                                color = if (chipPalette.textBrush != null) Color.Unspecified else chipPalette.inkPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemePickerSheetContent(
    selectedTheme: AppThemeId,
    onPickTheme: (AppThemeId) -> Unit
) {
    val p = LocalFretForgePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Choose UI Theme",
            style = MaterialTheme.typography.headlineSmall,
            color = p.ink()
        )
        Text(
            text = "Applies across Studio, Fretboard, Tablature, and Library.",
            style = MaterialTheme.typography.bodySmall,
            color = p.ink(p.inkSecondary)
        )
        AppThemeId.entries.forEach { theme ->
            val isSelected = theme == selectedTheme
            val tp = paletteForTheme(theme)
            Surface(
                color = tp.bg,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) p.primaryLight else p.outline,
                        shape = RoundedCornerShape(14.dp)
                    )
                    .clickable { onPickTheme(theme) }
                    .testTag("sheet_theme_${theme.name.lowercase()}")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val nameStyle = if (tp.textBrush != null) {
                            MaterialTheme.typography.titleMedium.copy(
                                brush = tp.textBrush,
                                fontWeight = FontWeight.Bold
                            )
                        } else {
                            MaterialTheme.typography.titleMedium.copy(
                                fontFamily = if (theme == AppThemeId.BURKE) ShareTechMonoFamily else MaterialTheme.typography.titleMedium.fontFamily,
                                shadow = tp.textShadow,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = theme.displayName,
                            style = nameStyle,
                            color = if (tp.textBrush != null) Color.Unspecified else tp.inkPrimary
                        )
                        Text(
                            text = theme.tagline,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = if (theme == AppThemeId.BURKE) ShareTechMonoFamily else MaterialTheme.typography.bodySmall.fontFamily,
                                shadow = tp.textShadow
                            ),
                            color = if (tp.textBrush != null) Color(0xFFFF9100) else tp.inkSecondary
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Selected theme",
                            tint = theme.previewAccent
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}
