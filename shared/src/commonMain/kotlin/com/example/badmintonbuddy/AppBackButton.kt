package com.example.badmintonbuddy

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The app's single back button style (originally the Settings screen's): a filled primary button with a
 * back arrow and a "Back" label. Colours come from the theme, so it is green normally, adapts in dark
 * mode, and is yellow-on-black in high contrast. The arrow is decorative; the text names the button
 * for screen readers (avoids TalkBack reading "Back, Back").
 */
@Composable
fun AppBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
        Text("Back", Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Clip)
    }
}
