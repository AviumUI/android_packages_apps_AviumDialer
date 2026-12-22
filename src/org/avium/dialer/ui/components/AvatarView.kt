package org.avium.dialer.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.avium.dialer.data.PhotoCache

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ContactAvatar(
    name: String,
    photoUri: String?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isMissed: Boolean = false,
    isFavorite: Boolean = false,
    isVerified: Boolean = false,
    overrideContainerColor: Color? = null,
    overrideContentColor: Color? = null,
) {
    val context = LocalContext.current
    var bitmap by remember(photoUri) { mutableStateOf<ImageBitmap?>(PhotoCache.getCached(photoUri)) }

    LaunchedEffect(photoUri) {
        if (!photoUri.isNullOrBlank() && bitmap == null) {
            bitmap = PhotoCache.load(context, photoUri)
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val (bgColor, fgColor) = remember(name, isMissed, colorScheme, overrideContainerColor, overrideContentColor) {
        when {
            overrideContainerColor != null && overrideContentColor != null ->
                overrideContainerColor to overrideContentColor
            isMissed -> colorScheme.errorContainer to colorScheme.onErrorContainer
            else -> {
                when ((name.hashCode() and 0x7FFFFFFF) % 3) {
                    0 -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
                    1 -> colorScheme.secondaryContainer to colorScheme.onSecondaryContainer
                    else -> colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
                }
            }
        }
    }

    val initial = remember(name) { extractMonogram(name) }
    val avatarShape = when {
        isVerified -> MaterialShapes.Cookie9Sided.toShape()
        isFavorite -> MaterialShapes.Heart.toShape()
        else -> when ((name.hashCode() and 0x7FFFFFFF) % 8) {
            0 -> MaterialShapes.Cookie7Sided.toShape()
            1 -> MaterialShapes.Clover4Leaf.toShape()
            2 -> MaterialShapes.Sunny.toShape()
            3 -> MaterialShapes.SoftBurst.toShape()
            4 -> MaterialShapes.Flower.toShape()
            5 -> MaterialShapes.Cookie4Sided.toShape()
            6 -> MaterialShapes.Oval.toShape()
            else -> MaterialShapes.Pill.toShape()
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(avatarShape)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = name,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop,
            )
        } else if (initial != null) {
            Text(
                text = initial,
                color = fgColor,
                fontSize = (size.value * 0.40f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = name,
                tint = fgColor,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

private fun extractMonogram(rawName: String): String? {
    val trimmed = rawName.trim()
    if (trimmed.isEmpty()) return null
    val first = trimmed.first()
    return if (first.isLetter()) {
        first.uppercaseChar().toString()
    } else {
        null
    }
}
