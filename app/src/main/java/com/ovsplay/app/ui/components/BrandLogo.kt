package com.ovsplay.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ovsplay.app.R
import com.ovsplay.app.core.branding.BrandConfig

/**
 * Single plug-and-play logo composable backed by R.drawable.ovsplay_logo_new.
 */
@Composable
fun BrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    cornerRadius: Dp = 10.dp
) {
    Image(
        painter = painterResource(id = R.drawable.ovsplay_logo_new),
        contentDescription = stringResource(R.string.cd_brand_logo, BrandConfig.APP_NAME),
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
    )
}

/**
 * Logo-matched two-tone wordmark ("OVS" + gradient "Play") mirroring R.drawable.ovsplay_logo_new
 * while maintaining crisp WCAG contrast on both dark and light themes.
 */
@Composable
fun BrandWordmark(
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
    ovsColor: Color = MaterialTheme.colorScheme.onBackground,
    maxLines: Int = 1,
    softWrap: Boolean = false,
    overflow: TextOverflow = TextOverflow.Clip
) {
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.45f
    val playColors = if (isDarkSurface) {
        listOf(
            Color(0xFF9B6BFF), // Violet glow from logo
            Color(0xFF3986F6), // Ocean blue core
            Color(0xFF47D1F5)  // Bright cyan highlight
        )
    } else {
        listOf(
            Color(0xFF6D28D9), // Deep violet for light backdrop contrast
            Color(0xFF1D4ED8), // Cobalt blue for light backdrop contrast
            Color(0xFF0E7490)  // Deep cyan-teal for light backdrop contrast
        )
    }

    val wordmarkText = buildAnnotatedString {
        withStyle(
            SpanStyle(
                color = ovsColor,
                fontWeight = FontWeight.ExtraBold
            )
        ) {
            append("OVS")
        }
        withStyle(
            SpanStyle(
                brush = Brush.horizontalGradient(colors = playColors),
                fontWeight = FontWeight.ExtraBold
            )
        ) {
            append("Play")
        }
    }

    Text(
        text = wordmarkText,
        style = style,
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = overflow,
        modifier = modifier
    )
}
