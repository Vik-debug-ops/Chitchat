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
    bubbleMeta = Color(0xFF667781),
    unreadBadge = WhatsAppGreen,
    readTick = ReadBlue,
    subtleDivider = Color(0xFFE9EDEF),
    pillBackground = Color(0xFFF0F2F5),
    headerBrand = EmeraldPrimary,
    onlineDot = WhatsAppGreen,
    isDark = false
)

private val DarkExtendedColors = ChitChatExtendedColors(
    outgoingBubble = DarkOutgoingBubble,
    incomingBubble = DarkIncomingBubble,
    chatBackground = DarkChatBg,
    bubbleMeta = Color(0xFF9FB0B8),
    unreadBadge = EmeraldBright,
    readTick = ReadBlue,
    subtleDivider = Color(0xFF1E2B33),
    pillBackground = Color(0xFF202C33),
    headerBrand = Color(0xFFE9EDEF),
    onlineDot = EmeraldBright,
    isDark = true
)

val LocalChitChatColors = staticCompositionLocalOf { LightExtendedColors }

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldBright,
    onPrimary = Color(0xFF06211A),
    primaryContainer = Color(0xFF0A332C),
    onPrimaryContainer = Color(0xFFD9FDD3),
    secondary = Color(0xFF8696A0),
    onSecondary = Color(0xFF111B21),
    secondaryContainer = Color(0xFF103529),
    onSecondaryContainer = Color(0xFFD9FDD3),
    tertiary = ReadBlue,
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainer = DarkSurfaceBar,
    surfaceContainerHigh = Color(0xFF233138),
    outline = DarkOutline,
    outlineVariant = Color(0xFF1F2C34),
    error = Color(0xFFF28B82)
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = TealTint,
    onPrimaryContainer = EmeraldDark,
    secondary = Color(0xFF54656F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8FDD2),
    onSecondaryContainer = Color(0xFF103529),
    tertiary = ReadBlue,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainer = LightSurfaceHigh,
    surfaceContainerHigh = Color(0xFFECEFF1),
    outline = LightOutline,
    outlineVariant = Color(0xFFEDF0F2),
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
