package com.king.buddy.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.king.buddy.BuddyApplication
import com.king.buddy.MainActivity
import com.king.buddy.engine.BuddyUi
import com.king.buddy.net.Link

private val Ink = Color(0xFF3B2F40)

/** Home-screen (and, where the OS allows, lock-screen) widget: mood, line and stats. */
class BuddyWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val graph = (context.applicationContext as BuddyApplication).graphOrNull
            ?: return provideContent { androidx.glance.text.Text("Open Pixel Buddy 🐾") }
        val ui = graph.engine.ui.value
        val name = graph.settings.value.name
        provideContent { Content(ui, name) }
    }

    @Composable
    private fun Content(ui: BuddyUi, name: String) {
        val bg = Color(ui.bodyColor)
        Column(
            modifier = GlanceModifier.fillMaxSize().background(bg).cornerRadius(20.dp).padding(12.dp)
                .clickable(actionStartActivity<MainActivity>()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ui.frame.mood.emoji, style = TextStyle(fontSize = 28.sp))
                Spacer(GlanceModifier.width(8.dp))
                Column {
                    Text(name, style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ColorProvider(Ink)))
                    Text(
                        "Lv ${ui.needs.level} · " + if (ui.link == Link.ONLINE) "with your PC" else "on its own",
                        style = TextStyle(fontSize = 12.sp, color = ColorProvider(Ink)),
                    )
                }
            }
            Spacer(GlanceModifier.height(6.dp))
            Text(ui.frame.line, maxLines = 2, style = TextStyle(fontSize = 13.sp, color = ColorProvider(Ink)))
            Spacer(GlanceModifier.height(6.dp))
            Stat("⚡", ui.needs.energy)
            Stat("🥕", 100f - ui.needs.hunger)
            Stat("💖", ui.needs.happiness)
        }
    }

    @Composable
    private fun Stat(icon: String, value: Float) {
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, style = TextStyle(fontSize = 11.sp))
            Spacer(GlanceModifier.width(6.dp))
            LinearProgressIndicator(
                progress = (value / 100f).coerceIn(0f, 1f),
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = ColorProvider(Ink),
                backgroundColor = ColorProvider(Color.White.copy(alpha = 0.6f)),
            )
        }
    }
}

class BuddyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BuddyWidget()
}
