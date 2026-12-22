package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

/** Local bundled full Persian/Arabic/Latin Vazirmatn font family — zero network font dependency. */
val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold)
)

val GoftarkhaniTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 40.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 32.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 29.sp
    ),
    titleLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 28.sp
    ),
    titleMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    titleSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 27.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 23.sp
    ),
    bodySmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 19.sp
    ),
    labelLarge = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelSmall = TextStyle(
        fontFamily = VazirmatnFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp
    )
)

fun scaledGoftarkhaniTypography(scale: Float): Typography {
    val factor = scale.coerceIn(0.85f, 1.35f)
    if (kotlin.math.abs(factor - 1f) < 0.005f) return GoftarkhaniTypography
    fun TextStyle.scaled(): TextStyle = copy(
        fontSize = fontSize * factor,
        lineHeight = lineHeight * factor
    )
    return GoftarkhaniTypography.copy(
        displayLarge = GoftarkhaniTypography.displayLarge.scaled(),
        displayMedium = GoftarkhaniTypography.displayMedium.scaled(),
        displaySmall = GoftarkhaniTypography.displaySmall.scaled(),
        headlineLarge = GoftarkhaniTypography.headlineLarge.scaled(),
        headlineMedium = GoftarkhaniTypography.headlineMedium.scaled(),
        headlineSmall = GoftarkhaniTypography.headlineSmall.scaled(),
        titleLarge = GoftarkhaniTypography.titleLarge.scaled(),
        titleMedium = GoftarkhaniTypography.titleMedium.scaled(),
        titleSmall = GoftarkhaniTypography.titleSmall.scaled(),
        bodyLarge = GoftarkhaniTypography.bodyLarge.scaled(),
        bodyMedium = GoftarkhaniTypography.bodyMedium.scaled(),
        bodySmall = GoftarkhaniTypography.bodySmall.scaled(),
        labelLarge = GoftarkhaniTypography.labelLarge.scaled(),
        labelMedium = GoftarkhaniTypography.labelMedium.scaled(),
        labelSmall = GoftarkhaniTypography.labelSmall.scaled()
    )
}
