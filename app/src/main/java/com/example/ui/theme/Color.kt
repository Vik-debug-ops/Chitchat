package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Brand Emerald & Mint palette inspired by modern WhatsApp
val EmeraldPrimary = Color(0xFF008069)
val EmeraldDark = Color(0xFF005C4B)
val EmeraldBright = Color(0xFF00A884)
val WhatsAppGreen = Color(0xFF25D366)
val MintContainer = Color(0xFFD9FDD3)
val MintSoft = Color(0xFFE7FFDB)
val TealTint = Color(0xFFD8F3EC)
val ReadBlue = Color(0xFF53BDEB)
val CallRed = Color(0xFFD93025)

// Light Neutrals
val LightBackground = Color(0xFFFFFFFF)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF0F2F5)
val LightSurfaceHigh = Color(0xFFF7F8FA)
val LightOutline = Color(0xFFE0E5E8)
val LightTextPrimary = Color(0xFF111B21)
val LightTextSecondary = Color(0xFF54656F)
val LightChatBg = Color(0xFFEFEAE2)

// Dark Neutrals
val DarkBackground = Color(0xFF0B141A)
val DarkSurface = Color(0xFF111B21)
val DarkSurfaceBar = Color(0xFF1F2C34)
val DarkSurfaceVariant = Color(0xFF202C33)
val DarkOutline = Color(0xFF2A3942)
val DarkTextPrimary = Color(0xFFE9EDEF)
val DarkTextSecondary = Color(0xFF8696A0)
val DarkOutgoingBubble = Color(0xFF005C4B)
val DarkIncomingBubble = Color(0xFF202C33)
val DarkChatBg = Color(0xFF0B141A)

// Curated Avatar Colors
val AvatarColorPalette = listOf(
    "#008069",
    "#1E88E5",
    "#8E24AA",
    "#E53935",
    "#F4511E",
    "#00897B",
    "#3949AB",
    "#D81B60",
    "#5E35B1",
    "#43A047"
)

// Status Card Gradient Styles
data class StatusPalette(val start: Color, val end: Color, val label: String)

fun statusPaletteFor(style: String): StatusPalette = when (style) {
    "SUNSET" -> StatusPalette(Color(0xFFFF7043), Color(0xFFD81B60), "Sunset")
    "OCEAN" -> StatusPalette(Color(0xFF0288D1), Color(0xFF00897B), "Ocean")
    "INDIGO" -> StatusPalette(Color(0xFF3949AB), Color(0xFF8E24AA), "Indigo")
    "SLATE" -> StatusPalette(Color(0xFF37474F), Color(0xFF111B21), "Slate")
    "ROSE" -> StatusPalette(Color(0xFFEC407A), Color(0xFFAB47BC), "Rose")
    else -> StatusPalette(Color(0xFF00A884), Color(0xFF005C4B), "Emerald")
}
