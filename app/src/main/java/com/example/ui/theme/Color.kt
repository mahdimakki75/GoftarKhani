package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import com.example.data.db.HighlightColor

// Core Brand & Calm Persian Library Palette
val JadePrimary = Color(0xFF12564B)
val JadeDeep = Color(0xFF0C3E36)
val JadeSoft = Color(0xFF1E7567)
val JadeContainerLight = Color(0xFFD6EAE4)
val OnJadeContainerLight = Color(0xFF092B25)

val IvoryBackground = Color(0xFFF7F6F1)
val IvorySurface = Color(0xFFFDFCF9)
val IvorySurfaceVariant = Color(0xFFECEAE1)
val IvoryBorder = Color(0xFFDCD8CA)

val InkPrimary = Color(0xFF192923)
val InkSecondary = Color(0xFF4B5D56)
val InkTertiary = Color(0xFF6A7B74)

// Decorative matte gold strictly for subtle accents, borders & icons
val MatteGold = Color(0xFFAD874A)
val MatteGoldSoft = Color(0x33AD874A)

// Dark Night Theme (Deep Jade Night)
val NightBackground = Color(0xFF0B1512)
val NightSurface = Color(0xFF11201C)
val NightSurfaceVariant = Color(0xFF192D27)
val NightBorder = Color(0xFF28423A)
val NightPrimary = Color(0xFF6CC4B2)
val OnNightPrimary = Color(0xFF06251F)
val NightPrimaryContainer = Color(0xFF184A41)
val OnNightPrimaryContainer = Color(0xFFD0F2EA)
val NightInkPrimary = Color(0xFFEAF2EE)
val NightInkSecondary = Color(0xFFAABDB6)

// Paper Reading Theme (Warm Sepia)
val PaperBackground = Color(0xFFF1E8D6)
val PaperSurface = Color(0xFFF6EFE0)
val PaperSurfaceVariant = Color(0xFFE7DCC6)
val PaperBorder = Color(0xFFD5C6AA)
val PaperInkPrimary = Color(0xFF2E2418)
val PaperInkSecondary = Color(0xFF645440)
val PaperPrimary = Color(0xFF1C5C4E)

// Status Colors
val ErrorRedLight = Color(0xFFB3261E)
val ErrorRedDark = Color(0xFFF2B8B5)
val WarningAmber = Color(0xFF9C6B14)
val SuccessJade = Color(0xFF1A6B58)

// 5 Soft Highlight Palette Colors (Light/Paper & Dark variants)
fun highlightFillColor(color: HighlightColor, isDark: Boolean): Color = when (color) {
    HighlightColor.YELLOW -> if (isDark) Color(0x669E8219) else Color(0x88F9E57B)
    HighlightColor.MINT -> if (isDark) Color(0x662B8A6E) else Color(0x889FE3C8)
    HighlightColor.BLUE -> if (isDark) Color(0x662D6FA8) else Color(0x88A7D3F8)
    HighlightColor.PINK -> if (isDark) Color(0x669E456B) else Color(0x88F6BCD2)
    HighlightColor.PURPLE -> if (isDark) Color(0x666E4AA8) else Color(0x88D0BDF7)
    HighlightColor.NONE -> Color.Transparent
}

fun highlightSwatchColor(color: HighlightColor): Color = when (color) {
    HighlightColor.YELLOW -> Color(0xFFEAD055)
    HighlightColor.MINT -> Color(0xFF69C9A5)
    HighlightColor.BLUE -> Color(0xFF72B5EE)
    HighlightColor.PINK -> Color(0xFFE58FB0)
    HighlightColor.PURPLE -> Color(0xFFB195EA)
    HighlightColor.NONE -> Color.Transparent
}

fun highlightUnderlineColor(color: HighlightColor, isDark: Boolean): Color = when (color) {
    HighlightColor.YELLOW -> if (isDark) Color(0xFFEAD055) else Color(0xFFC29B12)
    HighlightColor.MINT -> if (isDark) Color(0xFF69C9A5) else Color(0xFF1B8A66)
    HighlightColor.BLUE -> if (isDark) Color(0xFF72B5EE) else Color(0xFF2374BC)
    HighlightColor.PINK -> if (isDark) Color(0xFFE58FB0) else Color(0xFFBC4273)
    HighlightColor.PURPLE -> if (isDark) Color(0xFFB195EA) else Color(0xFF744BC2)
    HighlightColor.NONE -> if (isDark) NightPrimary else JadePrimary
}
