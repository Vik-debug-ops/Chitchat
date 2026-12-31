package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class ChitChatExtendedColors(
    val outgoingBubble: Color,
    val incomingBubble: Color,
    val chatBackground: Color,
    val bubbleMeta: Color,
    val unreadBadge: Color,
    val readTick: Color,
    val subtleDivider: Color,
    val pillBackground: Color,
    val headerBrand: Color,
    val onlineDot: Color,
    val isDark: Boolean
)

private val LightExtendedColors = ChitChatExtendedColors(
    outgoingBubble = MintContainer,
    incomingBubble = Color.White,
    chatBackground = LightChatBg,
    bubbleMeta = LightTextSecondary,
    unreadBadge = EmeraldBright,
    readTick = ReadBlue,
    subtleDivider = LightOutline,
    pillBackground = LightSurfaceVariant,
    headerBrand = EmeraldPrimary,
    onlineDot = EmeraldBright,
    isDark = false
)

private val DarkExtendedColors = ChitChatExtendedColors(
    outgoingBubble = DarkOutgoingBubble,
    incomingBubble = DarkIncomingBubble,
    chatBackground = DarkChatBg,
    bubbleMeta = DarkTextSecondary,
    unreadBadge = EmeraldBright,
    readTick = ReadBlue,
    subtleDivider = DarkOutline,
    pillBackground = DarkSurfaceVariant,
    headerBrand = DarkTextPrimary,
    onlineDot = EmeraldBright,
    isDark = true
)

val LocalChitChatColors = staticCompositionLocalOf { LightExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldBright,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF17463F),
    onPrimaryContainer = Color(0xFFD9F2E6),
    secondary = DarkTextSecondary,
    onSecondary = DarkBackground,
    secondaryContainer = Color(0xFF203F38),
    onSecondaryContainer = Color(0xFFD9F2E6),
    tertiary = ReadBlue,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainer = DarkSurfaceBar,
    surfaceContainerHigh = Color(0xFF27413B),
    outline = DarkOutline,
    outlineVariant = Color(0xFF29413B),
    error = Color(0xFFFFB4AB)
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = TealTint,
    onPrimaryContainer = EmeraldDark,
    secondary = LightTextSecondary,
    onSecondary = Color.White,
    secondaryContainer = MintSoft,
    onSecondaryContainer = EmeraldDark,
    tertiary = ReadBlue,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainer = LightSurfaceHigh,
    surfaceContainerHigh = Color(0xFFECEDE6),
    outline = LightOutline,
    outlineVariant = Color(0xFFECEDE6),
    error = CallRed
)

val ChitChatShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ChitChatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalChitChatColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = ChitChatShapes,
            content = content
        )
    }
}

object ChitChatThemeExtras {
    val colors: ChitChatExtendedColors
        @Composable get() = LocalChitChatColors.current
}
