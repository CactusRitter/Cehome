package com.cehome.app.shortcuts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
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
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import kotlinx.coroutines.launch

// As in Cemail's widgets: they cannot blur what is behind them, so a translucent panel in the accent's soft colours.
private val Panel = ColorProvider(day = Color(0xEBF3EEF8), night = Color(0xEB1F2133))
private val Chip = ColorProvider(day = Color(0xCCFFFFFF), night = Color(0x33FFFFFF))
private val ChipOn = ColorProvider(day = Color(0xFFDFE0FF), night = Color(0xFF3B3F8F))
private val Ink = ColorProvider(day = Color(0xFF1B1B1F), night = Color(0xFFE6E1E5))
private val InkSoft = ColorProvider(day = Color(0xFF5B5B66), night = Color(0xFFB4B0BA))
private val Accent = ColorProvider(day = Color(0xFF4A4FD8), night = Color(0xFFA9ADFF))

private val ShortcutKey = ActionParameters.Key<String>("shortcut")

suspend fun updateWidgets(context: Context) {
    if (GlanceAppWidgetManager(context).getGlanceIds(HomeWidget::class.java).isNotEmpty()) HomeWidget().updateAll(context)
}

/** Favourites (or rooms) and manual routines on the home screen, each switched or run with a tap, and "all off". */
class HomeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Read the house once if the widget has never had anything to show.
        if (Shortcuts.items(context).isEmpty()) {
            val app = context.applicationContext as CehomeApp
            runCatching { Shortcuts.publish(context, app.home.loadLights()) }
        }
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(context: Context) {
        val version by Shortcuts.changes.collectAsState()
        val busy by Shortcuts.busy.collectAsState()
        val failed by Shortcuts.failed.collectAsState()
        val entries = remember(version) { Shortcuts.items(context) + Shortcuts.routines(context) }

        fun tap(key: String) = actionRunCallback<TapShortcut>(actionParametersOf(ShortcutKey to key))

        Column(GlanceModifier.fillMaxSize().background(Panel).cornerRadius(28.dp).padding(12.dp)) {
            Row(GlanceModifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    context.getString(R.string.home_title),
                    GlanceModifier.defaultWeight().padding(start = 4.dp).clickable(actionStartActivity<MainActivity>()),
                    style = TextStyle(color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Box(GlanceModifier.background(Chip).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 7.dp).clickable(tap(Shortcuts.ALL_OFF))) {
                    val text = when {
                        Shortcuts.ALL_OFF in busy -> R.string.shortcut_busy
                        Shortcuts.ALL_OFF in failed -> R.string.shortcut_failed
                        else -> R.string.tile_all_off
                    }
                    Text(context.getString(text), style = TextStyle(color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium))
                }
            }
            if (entries.isEmpty()) {
                Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
                    Text(context.getString(R.string.widget_empty), style = TextStyle(color = InkSoft, fontSize = 13.sp))
                }
            } else {
                LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(entries.chunked(2)) { pair ->
                        Column {
                            Row(GlanceModifier.fillMaxWidth()) {
                                pair.forEachIndexed { i, item ->
                                    if (i > 0) Spacer(GlanceModifier.width(8.dp))
                                    val status = when {
                                        item.key in busy -> R.string.shortcut_busy
                                        item.key in failed -> R.string.shortcut_failed
                                        item.key.startsWith(Shortcuts.ROUTINE) -> R.string.routine_one
                                        item.on -> R.string.state_on
                                        else -> R.string.state_off
                                    }
                                    Column(
                                        GlanceModifier.defaultWeight().height(52.dp).background(if (item.on) ChipOn else Chip).cornerRadius(18.dp)
                                            .padding(horizontal = 12.dp, vertical = 7.dp).clickable(tap(item.key)),
                                    ) {
                                        Text(item.name, style = TextStyle(color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                                        Text(context.getString(status), style = TextStyle(color = InkSoft, fontSize = 12.sp), maxLines = 1)
                                    }
                                }
                                if (pair.size == 1) {
                                    Spacer(GlanceModifier.width(8.dp))
                                    Box(GlanceModifier.defaultWeight()) {}
                                }
                            }
                            Spacer(GlanceModifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

class TapShortcut : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val key = parameters[ShortcutKey] ?: return
        // A routine may last minutes, and Android gives a tap on a widget only some seconds: it runs in WorkManager, and
        // this only waits for its end to show it.
        val app = context.applicationContext as CehomeApp
        if (key.startsWith(Shortcuts.ROUTINE)) app.appScope.launch { Shortcuts.tap(app, key) } else Shortcuts.tap(context, key)
    }
}

class HomeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HomeWidget()
}
