package com.buddy.budget.portfolio.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.data.DriveLink
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val minuteFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** The average price of every stock in the imported carteira.db; tapping one shows what was paid for it over time. */
@Composable
fun AveragePriceContent(viewModel: PortfolioViewModel, modifier: Modifier) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::importLedger) }
    // Drive and file managers disagree on the type of a .db file, so every file is offered and checked on import.
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { viewModel.driveConsentAnswered(it.data) }
    LaunchedEffect(viewModel.driveConsent) {
        viewModel.driveConsent?.let {
            viewModel.driveConsentOpened()
            consent.launch(IntentSenderRequest.Builder(it.intentSender).build())
        }
    }
    AveragePriceList(viewModel.ledger, LocalDate.now(), modifier) {
        DriveSync(viewModel.driveLink, viewModel.syncingLedger, viewModel.syncError, { viewModel.syncLedger(askForAccess = true) }, viewModel::setDriveFolder)
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !viewModel.importingLedger, modifier = Modifier.fillMaxWidth()) {
            Text(tr(if (viewModel.importingLedger) "Importing…" else "Import carteira.db from a file"))
        }
    }
}

/** When carteira.db was last synced from Drive, and what went wrong since; or the way to set it up. */
@Composable
internal fun DriveSync(link: DriveLink, syncing: Boolean, error: String?, onSync: () -> Unit, onFolder: (String) -> Boolean) {
    var editing by remember { mutableStateOf(false) }
    val connected = link.folderId.isNotEmpty()
    if (connected) {
        Text(
            if (link.syncedAt.isEmpty()) tr("Not synced with Google Drive yet")
            else tr("Last synced with Google Drive on %s").format(LocalDateTime.parse(link.syncedAt).format(minuteFormat)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        error?.let {
            Text(tr("The last sync failed: %s").format(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Button(onClick = onSync, enabled = !syncing, modifier = Modifier.fillMaxWidth()) { Text(tr(if (syncing) "Syncing…" else "Sync now")) }
    }
    OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) {
        Text(tr(if (connected) "Change Drive folder" else "Sync with Google Drive"))
    }
    if (editing) FolderDialog(connected, onFolder) { editing = false }
}

@Composable
private fun FolderDialog(connected: Boolean, onFolder: (String) -> Boolean, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Drive folder")) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    invalid = false
                },
                label = { Text(tr("Link of the folder with carteira.db")) },
                supportingText = { Text(tr(if (invalid) "This is not the link of a Drive folder." else "Stays only on this phone, outside the backups. The app can read your Drive, never change it.")) },
                isError = invalid,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { if (onFolder(text)) onClose() else invalid = true }, enabled = text.isNotBlank()) { Text(tr("Save")) } },
        dismissButton = {
            Row {
                if (connected) {
                    TextButton(onClick = {
                        onFolder("")
                        onClose()
                    }) { Text(tr("Stop syncing")) }
                }
                TextButton(onClick = onClose) { Text(tr("Cancel")) }
            }
        },
    )
}

@Composable
internal fun AveragePriceList(ledger: Ledger?, today: LocalDate, modifier: Modifier = Modifier, source: @Composable () -> Unit) {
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
                    PurchasesChart(movements, today)
                    Text(
                        tr("Dots: the price of each purchase. Line: your average price. Dashed lines: splits and bonus shares, which lower the average because the same cost is shared by more shares. Sales lower the quantity and the cost but not the average, which only starts over after you sell everything."),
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
                        Text(tr("Sync or import carteira.db to see your average prices and what you paid over time."))
                    } else {
                        UpdatedOn(ledger)
                    }
                    source()
                }
            }
            items(ledger?.positions.orEmpty(), key = { it.ticker }) { stock -> StockCard(stock) { selected = stock.ticker } }
        }
    }
}

/** The chart under a readout of the purchases selected on it: there no finger covers it, and it covers no dots. */
@Composable
private fun PurchasesChart(movements: List<Movement>, today: LocalDate) {
    var selectedDay by remember(movements) { mutableStateOf<LocalDate?>(null) }
    val byDay = movements.filter { it.type == MovementType.BUY }.groupBy { it.date }
    val selected = selectedDay?.let { byDay[it] }
    Text(
        if (selected == null) tr("Press a dot, or slide across the chart, to see the price and quantity of a purchase.")
        else (listOf(selected.first().date.format(dayFormat)) + selected.map(::purchaseLine)).joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
        color = if (selected == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        // Room for the day with the most purchases, so the chart doesn't move under the finger.
        minLines = 1 + maxOf(1, byDay.values.maxOfOrNull { it.size } ?: 0),
    )
    AveragePriceChart(movements, today, selectedDay, { selectedDay = it }, Modifier.testTag("averagePriceChart"))
}

private fun purchaseLine(purchase: Movement) =
    listOfNotNull(purchase.price?.let { tr("R$ %s per share").format(money(it)) }, tr("quantity %s").format(quantity(purchase.quantity))).joinToString(" · ")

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
