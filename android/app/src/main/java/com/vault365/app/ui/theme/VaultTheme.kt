package com.vault365.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VaultColors {
    val EmeraldPrimary = Color(0xFF059669)
    val EmeraldDark = Color(0xFF047857)
    val EmeraldContainerLight = Color(0xFFD1FAE5)
    val EmeraldContainerDark = Color(0xFF064E3B)

    val SelectionBlue = Color(0xFF2563EB)
    val SelectionBlueContainerLight = Color(0xFFDBEAFE)
    val SelectionBlueContainerDark = Color(0xFF1E3A8A)

    val ReversalAmber = Color(0xFFD97706)
    val ReversalContainerLight = Color(0xFFFEF3C7)
    val ReversalContainerDark = Color(0xFF78350F)

    val LightBg = Color(0xFFF8FAFC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFF1F5F9)
    val LightOutline = Color(0xFFE2E8F0)
    val LightOnSurface = Color(0xFF0F172A)
    val LightOnSurfaceMuted = Color(0xFF475569)

    val DarkBg = Color(0xFF0B1120)
    val DarkSurface = Color(0xFF131C31)
    val DarkSurfaceVariant = Color(0xFF1E293B)
    val DarkOutline = Color(0xFF334155)
    val DarkOnSurface = Color(0xFFF8FAFC)
    val DarkOnSurfaceMuted = Color(0xFF94A3B8)
}

private val LightColorScheme = lightColorScheme(
    primary = VaultColors.EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = VaultColors.EmeraldContainerLight,
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = VaultColors.SelectionBlue,
    onSecondary = Color.White,
    secondaryContainer = VaultColors.SelectionBlueContainerLight,
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = VaultColors.ReversalAmber,
    onTertiary = Color.White,
    tertiaryContainer = VaultColors.ReversalContainerLight,
    onTertiaryContainer = Color(0xFF78350F),
    background = VaultColors.LightBg,
    onBackground = VaultColors.LightOnSurface,
    surface = VaultColors.LightSurface,
    onSurface = VaultColors.LightOnSurface,
    surfaceVariant = VaultColors.LightSurfaceVariant,
    onSurfaceVariant = VaultColors.LightOnSurfaceMuted,
    outline = VaultColors.LightOutline,
    error = Color(0xFFDC2626),
    onError = Color.White,
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF022C22),
    primaryContainer = VaultColors.EmeraldContainerDark,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = VaultColors.SelectionBlueContainerDark,
    onSecondaryContainer = Color(0xFFDBEAFE),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = VaultColors.ReversalContainerDark,
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = VaultColors.DarkBg,
    onBackground = VaultColors.DarkOnSurface,
    surface = VaultColors.DarkSurface,
    onSurface = VaultColors.DarkOnSurface,
    surfaceVariant = VaultColors.DarkSurfaceVariant,
    onSurfaceVariant = VaultColors.DarkOnSurfaceMuted,
    outline = VaultColors.DarkOutline,
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
)

val VaultTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun Vault365Theme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = VaultTypography,
        content = content,
    )
}
