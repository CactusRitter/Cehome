package com.cehome.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.centeredContent

/**
 * A screen opened over the tabs (a device, the Hub, a routine): its [header] stays put and the cards scroll below it,
 * down to the edge of the screen, as in the tabs and in Settings. In the tablet's window ([LocalInPanel]) it takes only
 * the height it needs.
 */
@Composable
fun DetailPage(header: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val inPanel = LocalInPanel.current
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    Column(if (inPanel) Modifier.fillMaxWidth() else Modifier.centeredContent().windowInsetsPadding(sides)) {
        Box(Modifier.padding(horizontal = 12.dp)) { header() }
        Column(
            Modifier.weight(1f, fill = !inPanel).verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)
                .then(if (inPanel) Modifier else Modifier.navigationBarsPadding()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}
