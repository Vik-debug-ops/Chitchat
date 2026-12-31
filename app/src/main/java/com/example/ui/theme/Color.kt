package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ChitChat brand system: deep teal, mint and warm off-white.
val EmeraldPrimary = Color(0xFF0B5D57)
val EmeraldDark = Color(0xFF084943)
val EmeraldBright = Color(0xFF0E7C6B)
val WhatsAppGreen = Color(0xFF0E7C6B)
val MintContainer = Color(0xFFD9F2E6)
val MintSoft = Color(0xFFEAF7F0)
val TealTint = Color(0xFFD9F2E6)
val ReadBlue = Color(0xFF287E9B)
val CallRed = Color(0xFFB42318)

// Warm, low-glare light surfaces from the approved UI concept.
val LightBackground = Color(0xFFF7F5EF)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF0F1EC)
val LightSurfaceHigh = Color(0xFFFBFAF6)
val LightOutline = Color(0xFFE3E5DD)
val LightTextPrimary = Color(0xFF15211F)
val LightTextSecondary = Color(0xFF5B6B68)
val LightChatBg = Color(0xFFF4F3ED)

// Dark mode keeps the same teal identity with comfortable contrast.
val DarkBackground = Color(0xFF0D1918)
val DarkSurface = Color(0xFF142321)
val DarkSurfaceBar = Color(0xFF1B302D)
val DarkSurfaceVariant = Color(0xFF203632)
val DarkOutline = Color(0xFF35514B)
val DarkTextPrimary = Color(0xFFEAF2EF)
val DarkTextSecondary = Color(0xFFA7BBB4)
val DarkOutgoingBubble = Color(0xFF0B5D57)
val DarkIncomingBubble = Color(0xFF203632)
val DarkChatBg = Color(0xFF0D1918)

// Curated avatar colours.
val AvatarColorPalette = listOf(
    "#0B5D57",
    "#287E9B",
    "#7657A6",
    "#B85C50",
    "#B77935",
    "#358477",
    "#465D9B",
    "#B45B83",
    "#6B5A91",
    "#54845B"
)

// Status card gradient styles.
data class StatusPalette(val start: Color, val end: Color, val label: String)

fun statusPaletteFor(style: String): StatusPalette = when (style) {
    "SUNSET" -> StatusPalette(Color(0xFFE18A61), Color(0xFFB85C83), "Sunset")
    "OCEAN" -> StatusPalette(Color(0xFF287E9B), Color(0xFF358477), "Ocean")
    "INDIGO" -> StatusPalette(Color(0xFF465D9B), Color(0xFF7657A6), "Indigo")
    "SLATE" -> StatusPalette(Color(0xFF35514B), Color(0xFF142321), "Slate")
    "ROSE" -> StatusPalette(Color(0xFFB45B83), Color(0xFF7657A6), "Rose")
    else -> StatusPalette(Color(0xFF0E7C6B), Color(0xFF0B5D57), "Emerald")
}
