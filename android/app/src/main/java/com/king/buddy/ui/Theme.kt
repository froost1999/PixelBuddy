package com.king.buddy.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Design tokens. One warm, soft palette (cream, rose, plum) to match the bunny; text is
 * plum, never pure black; every touch target is at least 48 dp; cards are big-radius and
 * lightly raised so the bunny stays the only thing that "pops".
 */
val Ink = Color(0xFF3A2433)          // primary text, ~12:1 on Cream
val InkMuted = Color(0xFF6E5866)     // secondary text, ~5.5:1 on Cream
val Cream = Color(0xFFFFF8F3)        // app background
val Blush = Color(0xFFFFE4EC)        // selected / container tint
val Rose = Color(0xFFC2477A)         // primary actions, ~4.8:1 on white
val Pink = Color(0xFFFF5C8A)         // accents (not for text)
val Leafy = Color(0xFF2E8B57)        // "on / connected"
val Amber = Color(0xFFB7791F)        // "connecting"
val Alert = Color(0xFFB3261E)        // errors

object Space { val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp }

@Composable
fun BuddyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Rose, onPrimary = Color.White,
            primaryContainer = Blush, onPrimaryContainer = Ink,
            secondary = Color(0xFF8E6A7E), onSecondary = Color.White,
            secondaryContainer = Blush, onSecondaryContainer = Ink,
            tertiary = Color(0xFF5B8DB8),
            surface = Cream, onSurface = Ink, surfaceVariant = Color(0xFFF6E9EE), onSurfaceVariant = InkMuted,
            background = Cream, onBackground = Ink, error = Alert,
            outline = Color(0xFFD9C3CD),
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier, shape = RoundedCornerShape(24.dp), color = Color.White.copy(alpha = 0.94f), shadowElevation = 1.dp) {
        Column(Modifier.padding(Space.l), verticalArrangement = Arrangement.spacedBy(Space.m), content = content)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, fontSize = 13.sp, lineHeight = 18.sp, color = InkMuted)
}

/** A screen's title row: optional back, title, and actions on the right. */
@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) { Text("← Back", fontSize = 15.sp) }
            Spacer(Modifier.width(Space.xs))
        }
        Text(title, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** A small rounded label: "🐾 Mochi · Lv 3", "● With KRUT-PC". */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, dot: Color? = null, color: Color = Color.White.copy(alpha = 0.8f)) {
    Surface(modifier, shape = RoundedCornerShape(50), color = color) {
        Row(Modifier.padding(horizontal = Space.m, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(8.dp).background(dot, CircleShape))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, fontSize = 13.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun BigButton(
    label: String,
    enabled: Boolean = true,
    width: Dp = 72.dp,
    height: Dp = 56.dp,
    fontSize: Int = 22,
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(width, height),
        contentPadding = PaddingValues(0.dp),
    ) { Text(label, fontSize = fontSize.sp) }
}

/** A whole-row toggle: tapping anywhere on the row flips it (bigger target than the switch alone). */
@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }
            .padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = if (enabled) Ink else Ink.copy(alpha = 0.4f))
            if (subtitle != null) Hint(subtitle)
        }
        Spacer(Modifier.width(Space.m))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
