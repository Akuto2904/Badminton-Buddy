package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Building blocks used by several screens. Look here before writing a header, card or label by hand;
// steppers are in Steppers.kt, switch rows in SwitchRow.kt. All colours come from the theme (Theme.kt).

/**
 * The app's single back button style: a filled primary button with a back arrow and a "Back" label.
 * Colours come from the theme, so it is green normally, adapts in dark mode, and is yellow-on-black in
 * high contrast. The arrow is decorative; the text names the button for screen readers (avoids TalkBack
 * reading "Back, Back").
 */
@Composable
fun AppBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
        Text("Back", Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Clip)
    }
}

/** Top row of a sub-screen: Back and the screen's title, which TalkBack can jump to as a heading. */
@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppBackButton(onClick = onBack)
        Text(title, Modifier.semantics { heading() }, style = style, fontWeight = FontWeight.Bold)
    }
}

/** Small bold label above a group, such as "RECENT ACTIVITY". Write [text] in capitals. */
@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Text(text, modifier, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
}

/** Card with a bold title (a TalkBack heading), an optional [icon] before it, and [content] below. */
@Composable
internal fun TitledCard(
    title: String,
    icon: (@Composable () -> Unit)? = null,
    spacing: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(spacing)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon?.invoke()
                Text(
                    title,
                    Modifier.padding(start = if (icon != null) 8.dp else 0.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            content()
        }
    }
}

/** Secondary text: hints, captions and empty states. */
@Composable
internal fun MutedText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium
) {
    Text(text, modifier, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A figure with its caption centred underneath, such as "42" over "Sessions". */
@Composable
internal fun StatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** The "›" at the end of a row that opens something. Decorative, so TalkBack skips it. */
@Composable
internal fun Chevron(style: TextStyle = MaterialTheme.typography.headlineSmall) {
    Text("›", Modifier.clearAndSetSemantics { }, style = style, color = MaterialTheme.colorScheme.primary)
}
