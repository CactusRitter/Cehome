package com.cehome.app.shortcuts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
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
import com.ce.kit.widget.NARROW_WIDGET
import com.ce.kit.widget.WidgetColors
import com.ce.kit.widget.WidgetHeader
import com.ce.kit.widget.WidgetMainButton
import com.ce.kit.widget.WidgetPage
import com.ce.kit.widget.WidgetTokens
import com.ce.kit.widget.widgetListEnd
import com.cehome.app.CehomeApp
import com.cehome.app.MainActivity
import com.cehome.app.R
import kotlinx.coroutines.launch

private val ShortcutKey = ActionParameters.Key<String>("shortcut")

suspend fun updateWidgets(context: Context) {
    if (GlanceAppWidgetManager(context).getGlanceIds(HomeWidget::class.java).isNotEmpty()) HomeWidget().updateAll(context)
}

/** Favourites (or rooms) and manual routines on the home screen, each switched or run with a tap, and "all off". */
class HomeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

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

        val settings by (context.applicationContext as CehomeApp).settings.state.collectAsState()
        val colors = WidgetColors(settings)
        val width = LocalSize.current.width
        // One column in a narrow widget, so the names fit; a third on a wide one.
        val columns = if (width < NARROW_WIDGET) 1 else if (width < WIDE_WIDGET) 2 else 3

        WidgetPage(colors) {
            WidgetHeader(
                title = context.getString(R.string.home_title),
                subtitle = when {
                    Shortcuts.ALL_OFF in busy -> context.getString(R.string.shortcut_busy)
                    Shortcuts.ALL_OFF in failed -> context.getString(R.string.shortcut_failed)
                    entries.isEmpty() -> null
                    else -> remember(version) { Shortcuts.lights(context) }.let { (on, total) ->
                        if (on == 0) context.getString(R.string.room_all_off)
                        else if (width < NARROW_WIDGET) context.getString(R.string.start_room_count, on, total)
                        else context.resources.getQuantityString(R.plurals.room_lights_on, on, on)
                    }
                },
                colors = colors,
                sideSlots = 1,
                onTitle = actionStartActivity<MainActivity>(),
                leading = if (width < NARROW_WIDGET) null else { {} },
                trailing = { WidgetMainButton(R.drawable.ic_tile_off, context.getString(R.string.tile_all_off), colors, tap(Shortcuts.ALL_OFF)) },
            )
            if (entries.isEmpty()) {
                Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
                    Text(context.getString(R.string.widget_empty), style = TextStyle(color = colors.secondary, fontSize = WidgetTokens.bodySize))
                }
            } else {
                LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(entries.chunked(columns)) { row ->
                        Column {
                            Row(GlanceModifier.fillMaxWidth()) {
                                for (c in 0 until columns) {
                                    if (c > 0) Spacer(GlanceModifier.width(8.dp))
                                    val item = row.getOrNull(c)
                                    if (item == null) {
                                        Box(GlanceModifier.defaultWeight()) {}
                                        continue
                                    }
                                    val status = when {
                                        item.key in busy -> R.string.shortcut_busy
                                        item.key in failed -> R.string.shortcut_failed
                                        item.key.startsWith(Shortcuts.ROUTINE) -> R.string.routine_one
                                        item.on -> R.string.state_on
                                        else -> R.string.state_off
                                    }
                                    Column(
                                        GlanceModifier.defaultWeight().height(52.dp).background(if (item.on) colors.chipOn else colors.chip).cornerRadius(16.dp)
                                            .padding(horizontal = 12.dp).clickable(tap(item.key)),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(item.name, style = TextStyle(color = colors.ink, fontSize = WidgetTokens.bodySize, fontWeight = FontWeight.Medium), maxLines = 1)
                                        Text(context.getString(status), style = TextStyle(color = colors.secondary, fontSize = WidgetTokens.smallSize), maxLines = 1)
                                    }
                                }
                            }
                            Spacer(GlanceModifier.height(8.dp))
                        }
                    }
                    widgetListEnd()
                }
            }
        }
    }
}

private val WIDE_WIDGET = 480.dp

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
