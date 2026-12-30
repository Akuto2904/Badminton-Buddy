package com.example.badmintonbuddy

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Building blocks used by several screens. Look here before writing a header, card or label by hand;
// steppers are in Steppers.kt, switch rows in SwitchRow.kt. All colours come from the theme (Theme.kt).

/**
 * The app's one back button: a plain arrow, so a screen's own action stays its strongest colour. Moved out by
 * the button's own margin, so the arrow lines up with what is below it.
 */
@Composable
internal fun AppBackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.offset(x = (-12).dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
    }
}

/** The name of a tab, on its first screen. Sub-screens use [ScreenHeader]. */
@Composable
internal fun TabTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { heading() },
    style = MaterialTheme.typography.headlineSmall,
    fontWeight = FontWeight.Bold
)

/** Top row of a sub-screen: Back and the screen's title, which TalkBack can jump to as a heading. */
@Composable
internal fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.headlineSmall
) {
    // Less than nothing, because the button is drawn 12 dp to the left of its place.
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
        AppBackButton(onBack)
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

/**
 * A card that opens and closes when its title is tapped, for groups people look into one at a time.
 * Closed, it still shows its [summary], so a page of these reads as a contents list with the current
 * values. Each remembers whether it is open. [active] marks the one in use: it is coloured and stays open.
 */
@Composable
internal fun ExpandableCard(
    title: String,
    summary: String? = null,
    icon: ImageVector? = null,
    startOpen: Boolean = false,
    active: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    var opened by rememberSaveable { mutableStateOf(startOpen) }
    val open = opened || active
    Card(
        Modifier.fillMaxWidth(),
        colors = if (active) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { opened = !open }
                .semantics {
                    heading()
                    // Offering one of these is how TalkBack knows to say "expanded" or "collapsed".
                    if (open) collapse { opened = false; true } else expand { opened = true; true }
                }
                .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            icon?.let { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                summary?.let { MutedText(it) }
            }
            Icon(
                if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        AnimatedVisibility(open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

/** A card of figures that opens the screen behind them: a [label] and "›" on top, the figures below. */
@Composable
internal fun FiguresCard(label: String, onOpen: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Card(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                Chevron()
            }
            content()
        }
    }
}

/** From this text size on, things that sit side by side at normal size go under each other. */
internal const val LARGE_TEXT = 1.3f

/** A card's title and [detail], with an [action] beside them, or under them when the text is large. */
@Composable
internal fun CardHeader(
    title: String,
    detail: String?,
    detailColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    action: @Composable () -> Unit
) {
    val words = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(
                title,
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = detailColor) }
        }
    }
    if (LocalDensity.current.fontScale > LARGE_TEXT) {
        Column {
            words(Modifier)
            action()
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            action()
        }
    }
}

/** One tile of a [TileGrid]: an icon and a title that open a screen. */
internal class TileItem(val title: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * Equal tiles in rows: two across on a phone, three where there is room, and one when large text needs
 * the full width. Tiles in a row share a height.
 */
@Composable
internal fun TileGrid(tiles: List<TileItem>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Room for text, not pixels: at 2× text a wide phone has as much as a narrow one at 1×.
        val roomForText = maxWidth / LocalDensity.current.fontScale
        val columns = when {
            roomForText < 220.dp -> 1
            roomForText < 560.dp -> 2
            else -> 3
        }.coerceAtMost(tiles.size)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun Tile(item: TileItem, modifier: Modifier) {
    Card(onClick = item.onClick, modifier = modifier) {
        Row(
            Modifier.fillMaxWidth().weight(1f).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** One card holding related rows, with a line between them. Pair it with [LinkRow]. */
@Composable
internal fun <T> RowsCard(rows: List<T>, modifier: Modifier = Modifier, row: @Composable (T) -> Unit) {
    Card(modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            row(item)
        }
    }
}

/**
 * A row that opens something: icon, [title] with an optional [overline] above and [detail] below, and "›".
 * The whole row is the target.
 */
@Composable
internal fun LinkRow(
    title: String,
    icon: ImageVector? = null,
    overline: String? = null,
    detail: String? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
        Column(Modifier.weight(1f)) {
            overline?.let { MutedText(it, style = MaterialTheme.typography.labelMedium) }
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            detail?.let { MutedText(it) }
        }
        Chevron()
    }
}

/**
 * A row that picks something, with less common actions behind "⋮": tapping the row runs [onPick], and
 * [actions] are the menu's items. [selected] adds a tick; leave it null where nothing stays selected.
 */
@Composable
internal fun PickRow(
    title: String,
    detail: String,
    pickLabel: String,
    selected: Boolean? = null,
    actions: List<Pair<String, () -> Unit>>,
    onPick: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 64.dp)
                .then(
                    if (selected == null) Modifier.clickable(role = Role.Button, onClickLabel = pickLabel, onClick = onPick)
                    else Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
                )
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                MutedText(detail, style = MaterialTheme.typography.bodySmall)
            }
            if (selected == true) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "More for $title")
            }
            AppMenu(expanded = menuOpen, onDismiss = { menuOpen = false }) {
                actions.forEach { (label, action) ->
                    DropdownMenuItem(
                        text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            menuOpen = false
                            action()
                        }
                    )
                }
            }
        }
    }
}

/**
 * Rows taken off a list but not deleted yet, so a slip can be undone. They are really deleted when the
 * list closes. Get one with [rememberRemovals].
 */
@Stable
internal class Removals<K> {
    var ids by mutableStateOf(emptySet<K>())
        private set

    fun remove(id: K) { ids = ids + id }
    fun undo(id: K) { ids = ids - id }
}

@Composable
internal fun <K> rememberRemovals(delete: (K) -> Unit): Removals<K> {
    val removals = remember { Removals<K>() }
    val currentDelete by rememberUpdatedState(delete)
    DisposableEffect(removals) { onDispose { removals.ids.forEach(currentDelete) } }
    return removals
}

/** Stands in for a row that was just removed. */
@Composable
internal fun RemovedRow(name: String, onUndo: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        MutedText("“$name” removed", Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite })
        TextButton(onClick = onUndo) { Text("Undo") }
    }
}

/**
 * A drop-down menu at the app's own text size. Menus, sheets and dialogs open in a window of their own,
 * which would otherwise go back to the phone's text size.
 */
@Composable
internal fun AppMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        CompositionLocalProvider(LocalDensity provides density) { content() }
    }
}

/** A sheet that slides up with a [title] and scrolling [content], at the app's own text size. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppSheet(title: String, onDismiss: () -> Unit, content: LazyListScope.() -> Unit) {
    val density = LocalDensity.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Opens to its full height: half-open sheets need a second gesture, which TalkBack users can miss.
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ) {
        CompositionLocalProvider(LocalDensity provides density) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                content()
            }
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

/** Small text with links: each part is its words and the web address it opens, or null for plain words. */
@Composable
internal fun LinkedText(vararg parts: Pair<String, String?>) {
    val uriHandler = LocalUriHandler.current
    val look = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    Text(
        buildAnnotatedString {
            parts.forEach { (words, url) ->
                if (url == null) append(words)
                // A phone without a browser must not crash the app.
                else withLink(LinkAnnotation.Url(url, look) { runCatching { uriHandler.openUri(url) } }) { append(words) }
            }
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** One line of a bulleted list. A second line of text lines up under the first. */
@Composable
internal fun BulletText(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("•", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A figure with its caption centred underneath, such as "42" over "Sessions". */
@Composable
internal fun StatColumn(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** Something the player should fix or know now. TalkBack reads it out when it appears. */
@Composable
internal fun WarningText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.error
)

/** Several [StatColumn]s in equal columns, two to a line when the text is large. Pairs are value to caption. */
@Composable
internal fun StatRow(stats: List<Pair<String, String>>) {
    val perLine = if (LocalDensity.current.fontScale > LARGE_TEXT) 2 else stats.size
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        stats.chunked(perLine).forEach { line ->
            Row(Modifier.fillMaxWidth()) {
                line.forEach { (value, label) -> StatColumn(value, label, Modifier.weight(1f)) }
                repeat(perLine - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** A titled card of facts, one per line: what it is on the left, its value on the right. A [note] can follow. */
@Composable
internal fun FactsCard(title: String, facts: List<Pair<String, String>>, note: String? = null) {
    TitledCard(title, spacing = 8.dp) {
        FactRows(facts)
        note?.let { CardNote(it) }
    }
}

/** The lines of a [FactsCard], for a card that has more in it. */
@Composable
internal fun FactRows(facts: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.forEachIndexed { index, (label, value) ->
            if (index > 0) HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { },
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MutedText(label, Modifier.weight(1f))
                Text(
                    value,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

/** Small print at the bottom of a card. */
@Composable
internal fun CardNote(text: String) = MutedText(text, Modifier.padding(top = 4.dp), MaterialTheme.typography.bodySmall)

/** The "›" at the end of a row that opens something. Decorative, so TalkBack skips it. */
@Composable
internal fun Chevron(style: TextStyle = MaterialTheme.typography.headlineSmall) {
    Text("›", Modifier.clearAndSetSemantics { }, style = style, color = MaterialTheme.colorScheme.primary)
}
