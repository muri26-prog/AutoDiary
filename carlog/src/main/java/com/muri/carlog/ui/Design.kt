package com.muri.carlog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.muri.carlog.core.Category
import com.muri.carlog.core.Status

/** The car of the app icon, as a vector icon for headers and empty screens (cropped to the car). */
val CarIcon: ImageVector by lazy {
    ImageVector.Builder("Car", 24.dp, 24.dp, 60f, 60f)
        .addGroup(translationX = -24f, translationY = -26f)
        .addPath(addPathNodes(CAR_PATH), fill = SolidColor(Color.Black))
        .clearGroup()
        .build()
}

private const val CAR_PATH = "M36,50l5,-11c1,-2.2 3,-3.5 5.4,-3.5h15.2c2.4,0 4.4,1.3 5.4,3.5l5,11c3.3,0.6 6,3.5 6,7v9c0,1.1 -0.9,2 -2,2h-3v3" +
    "c0,1.7 -1.3,3 -3,3h-3c-1.7,0 -3,-1.3 -3,-3v-3H44v3c0,1.7 -1.3,3 -3,3h-3c-1.7,0 -3,-1.3 -3,-3v-3h-3c-1.1,0 -2,-0.9 -2,-2v-9" +
    "c0,-3.5 2.7,-6.4 6,-7zM42.2,50h23.6l-3.7,-8.2c-0.3,-0.7 -1,-1.1 -1.8,-1.1H47.7c-0.8,0 -1.5,0.4 -1.8,1.1z" +
    "M39,62a3.5,3.5 0,1 0,0 -7a3.5,3.5 0,1 0,0 7zM69,62a3.5,3.5 0,1 0,0 -7a3.5,3.5 0,1 0,0 7z"

/** An icon for each kind of work, so lists can be scanned at a glance. */
fun Category?.icon(): ImageVector = when (this) {
    Category.INSPECTION -> Icons.Default.Search
    Category.TYRES_WINTER, Category.TYRES_SUMMER, Category.TYRES_NEW, Category.ALIGNMENT -> Icons.Default.Refresh
    Category.REPAIR -> Icons.Default.Warning
    null -> Icons.Default.DateRange
    else -> Icons.Default.Build
}

fun Status.icon(): ImageVector = when (this) {
    Status.OVERDUE, Status.DUE_SOON -> Icons.Default.Warning
    Status.CHECK, Status.UNKNOWN -> Icons.Default.Info
    Status.OK -> Icons.Default.CheckCircle
}

/** Round tinted bubble with an icon. */
@Composable
fun IconBubble(icon: ImageVector, tint: Color, background: Color, size: Dp = 40.dp, iconSize: Dp = 22.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Soft pill with a coloured dot and the status name. */
@Composable
fun StatusPill(status: Status, text: String = status.label) {
    Surface(color = status.container(), shape = CircleShape) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(status.color()))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Neutral pill for facts such as the plate, the year or a count. */
@Composable
fun InfoPill(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    Surface(color = color, shape = CircleShape, modifier = modifier) {
        Text(
            text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** The common card: rounded, flat, on the low surface colour. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = color)
    val shape = MaterialTheme.shapes.large
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

/** Card with an icon and a title, then its content. */
@Composable
fun TitledCard(
    title: String,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    AppCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                IconBubble(icon, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, 32.dp, 18.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            trailing()
        }
        Spacer(Modifier.size(2.dp))
        content()
    }
}

/** Small tile with a big number and a label, for the vehicle header. */
@Composable
fun StatTile(value: String, label: String, modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.onSurface) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.9f), shape = MaterialTheme.shapes.medium, modifier = modifier) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(value, style = StatNumber, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Picture of the model when one was found, else the car icon on a green circle. */
@Composable
fun VehicleAvatar(imageUrl: String?, size: Dp = 56.dp) {
    if (!imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.primaryContainer),
        )
    } else {
        Box(
            Modifier.size(size).clip(MaterialTheme.shapes.medium).background(
                Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)),
            ),
            contentAlignment = Alignment.Center,
        ) { Icon(CarIcon, null, tint = Color.White, modifier = Modifier.size(size * 0.62f)) }
    }
}

/** Friendly empty screen: icon, headline, text and the main action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(112.dp).clip(CircleShape).background(
                Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer)),
            ),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(60.dp)) }
        Spacer(Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.size(8.dp))
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(20.dp))
        action()
    }
}

/** Gradient behind the vehicle header. */
@Composable
fun headerBrush(): Brush = Brush.verticalGradient(
    listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface),
)
