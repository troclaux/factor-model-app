package com.buddy.budget.portfolio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.model.FactorDebug
import com.buddy.budget.portfolio.model.FactorGuide
import com.buddy.budget.portfolio.model.FactorPlan
import com.buddy.budget.portfolio.model.FactorReport
import com.buddy.budget.portfolio.model.FactorStatus
import com.buddy.budget.portfolio.model.Glossary
import com.buddy.budget.portfolio.model.FilingReport
import com.buddy.budget.portfolio.model.MissingMetrics
import com.buddy.budget.portfolio.model.percent
import com.buddy.budget.portfolio.model.shareCount
import kotlinx.coroutines.launch

@Composable
fun FactorsContent(viewModel: PortfolioViewModel, modifier: Modifier) {
    // Scores are calculated as soon as the tab opens, and again when the result is from an earlier day.
    LaunchedEffect(Unit) { viewModel.refreshFactorsIfNeeded() }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { InvestCard(viewModel) }
        viewModel.factorPlan?.let { plan ->
            viewModel.factorPlannedAt?.let { ranAt ->
                if (viewModel.factorPlanOutdated) {
                    item {
                        Text(
                            tr("Your holdings, the amount or the date changed since this was calculated. Tap Calculate orders for up-to-date orders."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                item {
                    Text(
                        tr("Calculated on %s at %s with Fundamentus data, against %d liquid B3 stocks.")
                            .format(ranAt.toLocalDate(), ranAt.toLocalTime(), plan.marketSize),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            viewModel.factorDebug?.let { debug ->
                if (MissingMetrics.of(plan, debug).isNotEmpty()) item { MissingMetricsCard(plan, debug) }
                item { FilingsCard(debug) }
                item { FactorReportActions(plan, debug) }
            }
            item { OrdersCard(plan) }
            item { ScoresCard(plan) }
            viewModel.factorDebug?.let { debug -> item { WhyCard(plan, debug) } }
        }
        item { TrackRecordCard(viewModel) }
        item { BookNoteCard() }
        item { GlossaryCard(FactorGuide.sections, tr("Each factor explained, with examples")) }
        item { GlossaryCard(listOf(tr("Factors") to Glossary.factors)) }
        viewModel.factorPlan?.let { plan -> viewModel.factorDebug?.let { debug -> item { DebugCard(plan, debug) } } }
    }
}

@Composable
private fun InvestCard(viewModel: PortfolioViewModel) {
    SectionCard(tr("This month")) {
        OutlinedTextField(
            value = viewModel.monthlyInvestment,
            onValueChange = { text -> viewModel.monthlyInvestment = text },
            label = { Text(tr("How much to invest this month (R$)")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            tr("Only the stocks in My portfolio (Portfolio → Holdings) are used. Nothing is ever sold."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = viewModel::calculateFactors,
            enabled = !viewModel.calculatingFactors,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            if (viewModel.calculatingFactors) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(tr("Fetching data…"))
            } else {
                Icon(Icons.Default.QueryStats, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr("Calculate orders"))
            }
        }
    }
}

/** Every metric that could not be obtained, with the ticker, the source, the reason and what was done without it. */
@Composable
private fun MissingMetricsCard(plan: FactorPlan, debug: FactorDebug) {
    val context = LocalContext.current
    val missing = MissingMetrics.of(plan, debug)
    SectionCard(tr("Metrics that could not be obtained")) {
        missing.groupBy { it.ticker }.forEach { (ticker, metrics) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ticker, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                metrics.forEach { metric ->
                    Text(
                        "• ${metric.metric} · ${metric.source}: ${metric.reason} → ${metric.effect}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Text(FactorReport.zeroNote(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(
            onClick = { copyToClipboard(context, "${debug.fetchedAt}\n" + missing.joinToString("\n") { it.text }) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, Modifier.size(18.dp))
            Text(tr("Copy error details"), Modifier.padding(start = 8.dp))
        }
    }
}

/** Fundamentus' figures that disagree with what the companies filed with CVM. */
@Composable
private fun FilingsCard(debug: FactorDebug) {
    SectionCard(FilingReport.title()) {
        val filings = debug.filings
        FilingReport.warnings(filings).forEach { warning ->
            Text("• $warning", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        FilingReport.notes(filings).forEach { note ->
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OrdersCard(plan: FactorPlan) {
    SectionCard(tr("Buy this month")) {
        val orders = plan.stocks.filter { it.sharesToBuy > 0 }
        if (plan.investment == 0.0) {
            Text(tr("Type how much to invest this month above to see what to buy."), style = MaterialTheme.typography.bodyMedium)
        } else if (orders.isEmpty()) {
            Text(tr("Nothing to buy: the amount doesn't cover one share of a stock below its target."), style = MaterialTheme.typography.bodyMedium)
        } else {
            TableRow(listOf(tr("Asset"), tr("Shares"), tr("Price"), tr("Cost")), header = true)
            orders.forEach { stock ->
                TableRow(listOf(stock.ticker, stock.sharesToBuy.toString(), money(stock.price ?: 0.0), money(stock.cost)))
            }
        }
        HorizontalDivider()
        TableRow(listOf(tr("Spent"), money(plan.spent)))
        TableRow(listOf(tr("Left over"), money(plan.leftover)))
    }
}

@Composable
private fun ScoresCard(plan: FactorPlan) {
    SectionCard(tr("Your stocks")) {
        Text(
            tr("Scores from 0 to 1 against the liquid B3 market: V value, P profitability/quality, S size (small is higher), M momentum (12-1 return against the Ibovespa, 0.5 is level)."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TableRow(listOf(tr("Asset"), tr("Score"), "V", "P", "S", "M"), header = true)
        plan.stocks.forEach { stock ->
            val scores = stock.scores
            TableRow(
                listOf(stock.ticker, score(scores?.composite), score(scores?.value), score(scores?.profitability), score(scores?.size), score(scores?.momentum)),
            )
        }
        HorizontalDivider()
        TableRow(listOf(tr("Asset"), tr("Held"), tr("Now"), tr("Target"), tr("After")), header = true)
        plan.stocks.forEach { stock ->
            TableRow(
                listOf(
                    stock.ticker,
                    stock.sharesHeld.shareCount(),
                    stock.currentWeight.percent(1),
                    stock.targetWeight.percent(1),
                    stock.weightAfter.percent(1),
                ),
            )
        }
    }
}

/** What drove each stock's score, as in the report. Tapping a stock shows its ratios against the market's. */
@Composable
private fun WhyCard(plan: FactorPlan, debug: FactorDebug) {
    val context = LocalContext.current
    var expandedTickers by rememberSaveable { mutableStateOf(listOf<String>()) }
    SectionCard(tr("Why each stock scored as it did")) {
        Text(
            tr("Tap a stock to compare its ratios with the median of the liquid B3 market."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { copyToClipboard(context, FactorReport.insights(plan, debug)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, Modifier.size(18.dp))
            Text(tr("Copy all explanations"), Modifier.padding(start = 8.dp))
        }
        plan.stocks.forEach { stock ->
            val expanded = stock.ticker in expandedTickers
            HorizontalDivider()
            Column(
                Modifier.fillMaxWidth().clickable(enabled = stock.metrics.isNotEmpty()) {
                    expandedTickers = if (expanded) expandedTickers - stock.ticker else expandedTickers + stock.ticker
                },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(shortTicker(stock.ticker), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(score(stock.scores?.composite), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { copyToClipboard(context, FactorReport.insights(plan, debug, listOf(stock))) }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = tr("Copy explanation of %s").format(shortTicker(stock.ticker)), Modifier.size(18.dp))
                    }
                    if (stock.metrics.isNotEmpty()) Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
                }
                FactorReport.why(plan, stock).forEachIndexed { index, line ->
                    // A stock that gets no money starts with the reason.
                    val excluded = index == 0 && stock.status != FactorStatus.OK
                    Text(
                        "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (excluded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (expanded) {
                    TableRow(listOf(tr("Metric"), tr("Value"), tr("Median"), tr("Score")), header = true, firstWeight = 3f)
                    stock.metrics.forEach { entry ->
                        TableRow(
                            listOf(
                                FactorReport.metricLabel(entry.metric),
                                FactorReport.metricValue(entry.metric, entry.value),
                                plan.marketMedians[entry.metric]?.let { FactorReport.metricValue(entry.metric, it) } ?: "–",
                                score(entry.score),
                            ),
                            firstWeight = 3f,
                        )
                    }
                }
            }
        }
    }
}

/** What the method takes from the book, shown on screen and in the PDF. */
internal fun bookPoints() = listOf(
    tr("Each stock is scored on the factors the book keeps for stocks: value, profitability/quality, size and momentum, each measured more than one way."),
    tr("Target weights lean toward higher scores, and each month's money goes to the stocks furthest below target, so you rebalance without selling."),
    tr("Factors go through long bad stretches; the book's advice is to stick with the plan and not judge it over a few years."),
    tr("Future premiums are likely smaller than the past ones, and a short list of stocks carries company-specific risk the book's funds avoid. This is a tool, not advice."),
)

@Composable
private fun BookNoteCard() {
    SectionCard(tr("How this follows the book")) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bookPoints().forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun FactorReportActions(plan: FactorPlan, debug: FactorDebug) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportingPdf by remember { mutableStateOf(false) }
    fun report() = FactorReport.research(plan, debug)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                exportingPdf = true
                scope.launch {
                    try {
                        shareFactorPdf(context, plan, debug)
                    } finally {
                        exportingPdf = false
                    }
                }
            },
            enabled = !exportingPdf,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null, Modifier.size(18.dp))
            Text(tr(if (exportingPdf) "Creating PDF…" else "Share PDF report"), Modifier.padding(start = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { copyToClipboard(context, report()) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, Modifier.size(18.dp))
                Text(tr("Copy for research"), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { shareText(context, report(), "factor_research.txt") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Share, contentDescription = null, Modifier.size(18.dp))
                Text(tr("Share"), Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** How the money of the purchases in carteira.db did against simple alternatives. */
@Composable
private fun TrackRecordCard(viewModel: PortfolioViewModel) {
    SectionCard(tr("Track record")) {
        Text(
            tr("What your purchases are worth today, against putting the same money on the same days in the Ibovespa, equally in each stock you held, or in proportion to your holdings. Dividends count. Shares you sold later count as if you still had them."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val since = viewModel.trackRecordSince
        if (viewModel.ledger == null || since == null) {
            Text(tr("Your orders come from carteira.db: sync or import it in Portfolio → Average price."), style = MaterialTheme.typography.bodyMedium)
        } else {
            DateField(tr("Purchases since"), since.toString(), viewModel::setTrackRecordSince)
            Button(onClick = viewModel::comparePurchases, enabled = !viewModel.comparingFactors, modifier = Modifier.fillMaxWidth()) {
                Text(tr(if (viewModel.comparingFactors) "Fetching data…" else "Compare"))
            }
        }
        viewModel.factorComparison?.let { comparison ->
            if (comparison.missing.isNotEmpty()) {
                WarningsCard(
                    listOf(
                        tr("No prices for %s. The money in them is counted at what was paid, with no gain or loss, so these results are incomplete. Tap Compare to try again.")
                            .format(comparison.missing.joinToString { shortTicker(it) }),
                    ) + comparison.errors.map { (ticker, reason) -> "$ticker: $reason" },
                )
            }
            TableRow(listOf(tr("Strategy"), tr("Invested"), tr("Value now"), tr("Return")), header = true)
            comparison.results.forEach { result ->
                TableRow(listOf(result.strategy.label, money(result.invested), money(result.value), result.gain.percent(1)))
            }
            Text(
                tr("A few months say little: the book judges factors over many years."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Download sizes and timings, plus a button that copies every number the calculation used. */
@Composable
private fun DebugCard(plan: FactorPlan, debug: FactorDebug) {
    val context = LocalContext.current
    SectionCard(tr("Debug")) {
        Text(
            tr("Fundamentus: %d rows in %d ms, %d liquid").format(debug.fundamentusRows, debug.fundamentusMillis, plan.marketSize) + "\n" +
                tr("Yahoo Finance: %d tickers in %d ms").format(debug.closes.size + debug.priceErrors.size, debug.yahooMillis),
            style = MaterialTheme.typography.bodySmall,
        )
        debug.priceErrors.forEach { (ticker, message) ->
            Text(tr("No prices for %s: %s").format(ticker, message), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(onClick = { copyToClipboard(context, FactorReport.debug(plan, debug)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.ContentCopy, contentDescription = null, Modifier.size(18.dp))
            Text(tr("Copy debug data"), Modifier.padding(start = 8.dp))
        }
    }
}

private fun score(value: Double?) = value?.let { "%.2f".format(it) } ?: "–"
