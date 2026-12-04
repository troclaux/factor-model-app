package com.buddy.budget.portfolio.ui

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.model.FactorDebug
import com.buddy.budget.portfolio.model.FactorPlan
import com.buddy.budget.portfolio.model.FactorReport
import com.buddy.budget.portfolio.model.Glossary
import com.buddy.budget.portfolio.model.percent
import com.buddy.budget.portfolio.model.shareCount
import kotlinx.coroutines.launch
import java.time.LocalDateTime

@Composable
fun FactorsContent(viewModel: PortfolioViewModel, modifier: Modifier) {
    // Market data changes daily: a result from an earlier day is recalculated as soon as the tab opens.
    LaunchedEffect(Unit) { viewModel.refreshFactorsIfFromEarlierDay() }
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
            viewModel.factorPlannedAt?.let { ranAt -> item { FactorReportActions(plan, ranAt) } }
            item { OrdersCard(plan) }
            item { ScoresCard(plan) }
        }
        item { BookNoteCard() }
        item { GlossaryCard(listOf(tr("Factors") to Glossary.factors)) }
        viewModel.factorPlan?.let { plan -> viewModel.factorDebug?.let { debug -> item { DebugCard(plan, debug) } } }
    }
}

@Composable
private fun InvestCard(viewModel: PortfolioViewModel) {
    SectionCard(tr("This month")) {
        OutlinedTextField(
            value = viewModel.settings.monthlyInvestment,
            onValueChange = { text -> viewModel.update { it.copy(monthlyInvestment = text) } },
            label = { Text(tr("How much to invest this month (R$)")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            tr("Only the stocks in My portfolio (Setup) are used. Nothing is ever sold."),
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

@Composable
private fun OrdersCard(plan: FactorPlan) {
    SectionCard(tr("Buy this month")) {
        val orders = plan.stocks.filter { it.sharesToBuy > 0 }
        if (orders.isEmpty()) {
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
            tr("Scores from 0 to 1 against the liquid B3 market: V value, P profitability/quality, S size (small is higher), M momentum (beat the Ibovespa)."),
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
        FactorReport.notes(plan).forEach { note ->
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
private fun FactorReportActions(plan: FactorPlan, calculatedAt: LocalDateTime) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportingPdf by remember { mutableStateOf(false) }
    fun report() = FactorReport.text(plan, calculatedAt)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                exportingPdf = true
                scope.launch {
                    try {
                        shareFactorPdf(context, plan, calculatedAt)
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
                Text(tr("Copy report"), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = { shareText(context, report(), "factor_orders.txt") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Share, contentDescription = null, Modifier.size(18.dp))
                Text(tr("Share"), Modifier.padding(start = 8.dp))
            }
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
