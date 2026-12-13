package com.geckolens.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.geckolens.R

val Dash = FontFamily(Font(R.font.pip_dash))

private fun type(size: Int, height: Int, weight: FontWeight, spacing: Double) =
    TextStyle(fontSize = size.sp, lineHeight = height.sp, fontWeight = weight,
        letterSpacing = spacing.sp, fontFeatureSettings = "tnum")

val Typography = Typography(
    headlineMedium = type(30, 35, FontWeight.Black, -1.0),
    titleLarge = type(22, 27, FontWeight.Bold, -.6),
    titleMedium = type(17, 22, FontWeight.Bold, -.35),
    bodyLarge = type(16, 22, FontWeight.Normal, -.1),
    bodyMedium = type(14, 20, FontWeight.Normal, .0),
    bodySmall = type(12, 17, FontWeight.Normal, .0),
    labelLarge = type(14, 18, FontWeight.Bold, -.1),
    labelMedium = type(13, 17, FontWeight.Medium, .0),
    labelSmall = type(11, 15, FontWeight.Medium, .1),
)
