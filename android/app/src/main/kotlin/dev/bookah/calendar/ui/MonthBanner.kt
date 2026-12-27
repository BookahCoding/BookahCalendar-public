package dev.bookah.calendar.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * The month banner of the Schedule, the Month view and the strip in the drawer: the month's picture, with the name on a scrim
 * of the Surface colour on the left. Static: no animation. In high text contrast mode the picture is dropped and only the label stays.
 */
@Composable
fun MonthBanner(month: Month, title: String, height: Dp = 120.dp, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    val t = LocalThemeColors.current
    val surface = MaterialTheme.colorScheme.surface
    val highContrast = dev.bookah.calendar.platform.highTextContrast()
    val darkTheme = surface.luminance() < 0.5f
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(16.dp)).background(lerp(t.surface3, t.secondary, 0.22f))) {
        if (!highContrast) {
            val bitmap = dev.bookah.calendar.platform.monthPicture(month)
            Image(bitmap, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd)
            // on a dark theme the bright paper of the picture is dimmed a little
            if (darkTheme) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
        }
        if (showTitle) {
            // scrim behind the label, fading out to the right
            val solid = if (highContrast) 1f else 0.9f
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to surface.copy(alpha = solid), 0.35f to surface.copy(alpha = if (highContrast) 1f else 0.72f), 0.6f to Color.Transparent)))
            Text(title, Modifier.align(Alignment.CenterStart).padding(start = 18.dp), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

fun monthTitle(month: Month, year: Int, locale: Locale = Locale.getDefault()) = month.getDisplayName(TextStyle.FULL_STANDALONE, locale) + " " + year
