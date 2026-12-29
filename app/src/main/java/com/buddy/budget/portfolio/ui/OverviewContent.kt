package com.buddy.budget.portfolio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buddy.budget.i18n.tr
import com.buddy.budget.pdf.PdfWriter
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.model.HoldingValue
import com.buddy.budget.portfolio.model.InputMode
import com.buddy.budget.portfolio.model.percent
import com.buddy.budget.portfolio.model.shareCount
import com.buddy.budget.portfolio.model.valueHoldings
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val RING_WIDTH = 52.dp
/** How far the highlighted slice sticks out of the ring. */
private val POP_OUT = 8.dp

/** What you hold now: total value, a pie and each stock's share and value at the latest price. */
@Composable
fun OverviewContent(viewModel: PortfolioViewModel, modifier: Modifier) {
    val holdings = viewModel.heldShares
    val scroll = rememberScrollState()
    LaunchedEffect(holdings.keys, viewModel.refreshingHoldings) { viewModel.refreshHoldingsIfNeeded() }
    LaunchedEffect(viewModel.proventoTickers) { viewModel.checkProventosIfDue() }

    Column(
        modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val proventoTickers = viewModel.proventoTickers
        if (proventoTickers.isNotEmpty()) {
            ProventosCard(viewModel.proventoLog, proventoTickers, viewModel.checkingProventos, viewModel::checkProventos, viewModel::markProventosSeen)
        }
        if (holdings.isEmpty()) {
            Text(
                if (viewModel.settings.current.mode != InputMode.SHARES) tr("Enter My portfolio as share counts in Portfolio → Holdings.")
                else tr("Enter the shares you hold in Portfolio → Holdings, or import them."),
            )
            Button(onClick = { viewModel.portfolioTab = 2 }) { Text(tr("Holdings")) }
        } else {
            HoldingsCard(viewModel, holdings, scroll)
        }
    }
}

@Composable
private fun HoldingsCard(viewModel: PortfolioViewModel, holdings: Map<String, Double>, scroll: ScrollState) {
    val scope = rememberCoroutineScope()
    var pieTop by remember { mutableIntStateOf(0) }
    val values = valueHoldings(holdings, viewModel.holdingPrices)
    // By position in My portfolio, so a stock keeps its color when prices change.
    val colors = holdings.keys.withIndex().associate { (index, ticker) -> ticker to Color(PdfWriter.pieColor(index)) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val highlighted = selected?.takeIf { ticker -> values.any { it.ticker == ticker } }
    val toggle = { ticker: String -> selected = if (ticker == selected) null else ticker }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("My portfolio"), style = MaterialTheme.typography.titleMedium)
            if (values.isNotEmpty()) {
                Column {
                    Text("R$ ${money(values.sumOf { it.value })}", style = MaterialTheme.typography.headlineMedium)
                    viewModel.holdingsPricedAt?.let { pricedAt ->
                        Text(
                            tr("Prices updated on %s at %s").format(pricedAt.toLocalDate(), "%tR".format(pricedAt)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            OutlinedButton(onClick = viewModel::refreshHoldings, enabled = !viewModel.refreshingHoldings, modifier = Modifier.fillMaxWidth()) {
                if (viewModel.refreshingHoldings) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.Refresh, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (viewModel.refreshingHoldings) tr("Fetching prices…") else tr("Refresh prices"))
            }
            val errors = viewModel.holdingPriceErrors.filterKeys { it in holdings }
            if (errors.isNotEmpty()) {
                Text(
                    tr("No prices for %s: %s").format(errors.keys.joinToString { shortTicker(it) }, errors.values.first()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (values.isNotEmpty()) {
                HoldingsPie(
                    values, colors, highlighted, toggle,
                    Modifier.align(Alignment.CenterHorizontally).onPlaced { pieTop = it.positionInParent().y.toInt() }.size(290.dp),
                )
                Column {
                    values.forEach { holding ->
                        HoldingRow(holding, colors.getValue(holding.ticker), holding.ticker == highlighted) {
                            // Back up to the ring if it is scrolled off, to see the slice.
                            if (holding.ticker != highlighted && scroll.value > pieTop) scope.launch { scroll.animateScrollTo(pieTop) }
                            toggle(holding.ticker)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(holding: HoldingValue, color: Color, highlighted: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (highlighted) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(shortTicker(holding.ticker), style = MaterialTheme.typography.bodyLarge)
            Text(
                "${holding.shares.shareCount()} × R$ ${money(holding.price)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(holding.weight.percent(1), style = MaterialTheme.typography.titleMedium)
        Text("R$ ${money(holding.value)}", Modifier.width(120.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * A ring with slices clockwise from the top in the order of [values]. The highlighted stock stands out and is named in the
 * middle, so slices too thin for a label can be read too.
 */
@Composable
private fun HoldingsPie(values: List<HoldingValue>, colors: Map<String, Color>, highlighted: String?, onTap: (String) -> Unit, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    // The card's own color, so the lines between slices look like gaps.
    val separator = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(values, highlighted) {
                detectTapGestures { tap ->
                    val offset = tap - Offset(size.width / 2f, size.height / 2f)
                    val distance = offset.getDistance()
                    if (distance > size.width / 2f || distance < size.width / 2f - (RING_WIDTH + POP_OUT).toPx()) return@detectTapGestures
                    // Share of a full turn, clockwise from the top.
                    val turn = (atan2(offset.x, -offset.y) / (2 * PI) + 1) % 1
                    var end = 0.0
                    values.firstOrNull { holding -> end += holding.weight; turn < end }?.let { onTap(it.ticker) }
                }
            },
        ) {
            val popOut = POP_OUT.toPx()
            val outer = size.width / 2 - popOut
            val inner = outer - RING_WIDTH.toPx()
            fun pointAt(degrees: Float, radius: Float) = center + Offset(cos(degrees * PI.toFloat() / 180), sin(degrees * PI.toFloat() / 180)) * radius
            fun ringSlice(color: Color, start: Float, sweep: Float, outerRadius: Float, alpha: Float) {
                val middle = (inner + outerRadius) / 2
                drawArc(color, start, sweep, useCenter = false, center - Offset(middle, middle), Size(middle * 2, middle * 2), alpha, Stroke(outerRadius - inner))
            }

            var start = -90f
            values.forEach { holding ->
                val color = colors.getValue(holding.ticker)
                val sweep = (holding.weight * 360).toFloat()
                val faded = highlighted != null && holding.ticker != highlighted
                ringSlice(color, start, sweep, if (holding.ticker == highlighted) outer + popOut else outer, if (faded) 0.25f else 1f)
                if (holding.weight >= 0.06 && !faded) {
                    val style = TextStyle(fontSize = 11.sp, color = if (color.luminance() > 0.3f) Color.Black else Color.White)
                    val label = measurer.measure(shortTicker(holding.ticker), style)
                    drawText(label, topLeft = pointAt(start + sweep / 2, (inner + outer) / 2) - Offset(label.size.width / 2f, label.size.height / 2f))
                }
                start += sweep
            }
            if (values.size > 1) {
                var boundary = -90f
                values.forEach { holding ->
                    drawLine(separator, pointAt(boundary, inner), pointAt(boundary, outer + popOut), 1.5.dp.toPx())
                    boundary += (holding.weight * 360).toFloat()
                }
            }
        }
        val holding = values.firstOrNull { it.ticker == highlighted }
        Column(Modifier.width(140.dp), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (holding == null) {
                Text(
                    tr("Tap a slice or a stock below"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(shortTicker(holding.ticker), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text(holding.weight.percent(1), style = MaterialTheme.typography.headlineMedium, maxLines = 1)
                Text("R$ ${money(holding.value)}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(tr("%s shares").format(holding.shares.shareCount()), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            }
        }
    }
}
