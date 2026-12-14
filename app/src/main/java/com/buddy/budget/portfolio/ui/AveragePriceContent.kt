package com.buddy.budget.portfolio.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.Movement
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** The average price of every stock in the imported carteira.db; tapping one shows what was paid for it over time. */
@Composable
fun AveragePriceContent(viewModel: PortfolioViewModel, modifier: Modifier) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importLedger) }
    // Drive and file managers disagree on the type of a .db file, so every file is offered and checked on import.
    AveragePriceList(viewModel.ledger, viewModel.importingLedger, LocalDate.now(), { picker.launch(arrayOf("*/*")) }, modifier)
}

@Composable
internal fun AveragePriceList(ledger: Ledger?, importing: Boolean, today: LocalDate, onImport: () -> Unit, modifier: Modifier = Modifier) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val position = ledger?.positions?.find { it.ticker == selected }
    BackHandler(enabled = position != null) { selected = null }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (ledger != null && position != null) {
            val movements = ledger.movements.filter { it.ticker == position.ticker }
            item { StockHeader(position) { selected = null } }
            item { UpdatedOn(ledger) }
            item {
                SectionCard(tr("Prices paid until today")) {
                    AveragePriceChart(movements, today)
                    Text(
                        tr("Dots: the price of each purchase. Line: your average price. Dashed lines: splits and bonus shares, which lower the average because the same cost is shared by more shares."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionCard(tr("History")) {
                    movements.asReversed().forEachIndexed { index, movement ->
                        if (index > 0) HorizontalDivider()
                        MovementRow(movement)
                    }
                }
            }
        } else {
            item {
                SectionCard(tr("Average price")) {
                    if (ledger == null || ledger.movements.isEmpty()) {
                        Text(tr("Import carteira.db to see your average prices and what you paid over time."))
                    } else {
                        UpdatedOn(ledger)
                    }
                    OutlinedButton(onClick = onImport, enabled = !importing, modifier = Modifier.fillMaxWidth()) {
                        Text(tr(if (importing) "Importing…" else "Import carteira.db"))
                    }
                    Text(
                        tr("Pick the file from Google Drive or this phone. The app only reads it: the original never changes."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(ledger?.positions.orEmpty(), key = { it.ticker }) { stock -> StockCard(stock) { selected = stock.ticker } }
        }
    }
}

@Composable
private fun UpdatedOn(ledger: Ledger) {
    Text(
        tr("Data updated on %s · last order on %s").format(ledger.updatedOn?.format(dayFormat) ?: "—", ledger.lastOrderOn?.format(dayFormat) ?: "—"),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun StockCard(position: Movement, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(position.ticker, style = MaterialTheme.typography.titleMedium)
                Text(position.company ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(holding(position), style = MaterialTheme.typography.bodySmall)
            }
            position.averageAfter?.let { Text(price(it), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun StockHeader(position: Movement, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back")) }
        Column(Modifier.weight(1f)) {
            Text(position.ticker, style = MaterialTheme.typography.titleLarge)
            Text(position.company ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(holding(position), style = MaterialTheme.typography.bodyMedium)
        }
        position.averageAfter?.let { average ->
            Column(horizontalAlignment = Alignment.End) {
                Text(tr("Average price"), style = MaterialTheme.typography.labelSmall)
                Text(price(average), style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

private fun holding(position: Movement) =
    if (position.sharesAfter > 0) tr("%s shares · cost R$ %s").format(quantity(position.sharesAfter), money(position.costAfter))
    else tr("Nothing held now")

@Composable
private fun MovementRow(movement: Movement) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text("${movement.date.format(dayFormat)} · ${movement.type.label}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            movement.price?.let { Text("R$ " + money(it), style = MaterialTheme.typography.titleSmall) }
        }
        val details = listOfNotNull(
            tr("quantity %s").format(quantity(abs(movement.quantity))),
            movement.total?.let { tr("total R$ %s").format(money(it)) },
            movement.factor,
            movement.bonusCost?.let { tr("assigned cost R$ %s per share").format(money(it)) },
            movement.result?.let { tr("result R$ %s").format(money(it)) },
            movement.averageAfter?.let { tr("average after %s").format(price(it)) },
        )
        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        movement.proven?.let { proven ->
            Text(
                tr(if (proven) "proven by a brokerage note" else "not proven"),
                style = MaterialTheme.typography.bodySmall,
                color = if (proven) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** An average price, with the 4 decimals the database shows. */
private fun price(value: Double) = "R$ " + "%,.4f".format(value)

/** Whole shares without decimals, fractions with up to 2. */
private fun quantity(value: Double): String {
    val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_EVEN)
    return if (rounded.stripTrailingZeros().scale() <= 0) "%,.0f".format(rounded) else "%,.2f".format(rounded)
}
