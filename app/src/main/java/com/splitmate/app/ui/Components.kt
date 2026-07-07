package com.splitmate.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.splitmate.app.data.ImageStore
import com.splitmate.app.data.Repository
import com.splitmate.app.model.Currencies
import com.splitmate.app.model.Person
import com.splitmate.app.ui.theme.avatarColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats an amount in the GROUP currency the Admin picked in Settings —
 * the same on every phone, regardless of each phone's language/region.
 * Amounts are stored as integer subunits (halala/paisa/cents), so
 * splits are exact for every supported currency.
 */
fun formatCents(cents: Long): String {
    val symbol = Currencies.symbol(Repository.state.currencyCode)
    return symbol + String.format(Locale.US, "%,.2f", cents / 100.0)
}

fun formatDay(millis: Long): String =
    SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(millis))

fun formatDayYear(millis: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(millis))

/** Parses user input like "12.5" or "12,50" into integer cents, or null. */
fun parseAmountToCents(input: String): Long? {
    val normalized = input.trim().replace(',', '.')
    val value = normalized.toDoubleOrNull() ?: return null
    if (value <= 0 || value > 9_999_999.0) return null
    return Math.round(value * 100.0)
}

/**
 * Round avatar. Shows the person's local profile photo if one was set,
 * otherwise a colored circle with their initial. Tapping (when [onClick]
 * is provided) lets the caller change the photo.
 */
@Composable
fun Avatar(person: Person, size: Dp = 44.dp, onClick: (() -> Unit)? = null) {
    val context = LocalContext.current
    val version = ImageStore.version
    val bitmap = remember(person.id, version) {
        ImageStore.load(context, ImageStore.KIND_PERSON, person.id, maxDim = 256)
    }
    var modifier = Modifier
        .size(size)
        .clip(CircleShape)
    if (onClick != null) modifier = modifier.clickable { onClick() }

    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = person.name,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(avatarColor(person.colorIndex)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = person.name.take(1).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp
            )
        }
    }
}

/** Dashed leader line between a label and an amount. */
@Composable
fun RowScope.DottedLeader(color: Color) {
    Canvas(
        modifier = Modifier
            .weight(1f)
            .padding(horizontal = 10.dp)
            .height(2.dp)
            .align(Alignment.CenterVertically)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 3f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 10f))
        )
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 10.dp)
    )
}
