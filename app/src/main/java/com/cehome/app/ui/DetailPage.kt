package com.cehome.app.ui

import com.ce.kit.ui.fadingTop
import com.ce.kit.ui.CeUnderHeader
import com.ce.kit.ui.CeSizes
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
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
 * A screen opened over the tabs (a device, the Hub, a routine): its [header] stays put and the cards scroll under it,
 * blurred, down to the edge of the screen, as in the tabs and in Settings. It draws the background. In the tablet's window ([LocalInPanel]) it takes only
 * the height it needs.
 */
@Composable
fun DetailPage(header: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val cards: @Composable (Modifier) -> Unit = { modifier -> Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
    if (LocalInPanel.current) Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(horizontal = 12.dp)) { header() }
        cards(Modifier.weight(1f, fill = false).fadingTop(scroll).verticalScroll(scroll).padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp))
        return
    }
    val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    CeUnderHeader(scroll.canScrollBackward, { Box(Modifier.centeredHeader().windowInsetsPadding(sides).padding(horizontal = 12.dp)) { header() } }, background = true) { top ->
        cards(Modifier.centeredContent().windowInsetsPadding(sides).verticalScroll(scroll).padding(start = 12.dp, end = 12.dp, top = top + 8.dp, bottom = 12.dp).navigationBarsPadding())
    }
}

/** As wide as the cards below it, without taking their height. */
private fun Modifier.centeredHeader(): Modifier = fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = CeSizes.maxContentWidth).fillMaxWidth()
