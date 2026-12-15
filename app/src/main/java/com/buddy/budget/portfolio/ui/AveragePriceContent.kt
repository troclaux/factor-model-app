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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.PortfolioViewModel
import com.buddy.budget.portfolio.data.DriveLink
import com.buddy.budget.portfolio.model.DividendYear
import com.buddy.budget.portfolio.model.FractionAuction
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.MonthReport
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import com.buddy.budget.portfolio.model.Position
import com.buddy.budget.portfolio.model.YearPosition
import com.buddy.budget.portfolio.model.percent
import com.buddy.budget.ui.theme.Green500
import com.buddy.budget.ui.theme.Green900
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val shortDayFormat = DateTimeFormatter.ofPattern("dd/MM")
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
    LaunchedEffect(viewModel.ledger) { viewModel.refreshLedgerPrices() }
    AveragePriceList(viewModel.ledger, viewModel.ledgerPrices, LocalDate.now(), modifier) {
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

/** Pages of the whole portfolio, besides the list of stocks and one stock's detail. */
private enum class LedgerPage { YEARS, DIVIDENDS, MONTHS, QUALITY }

@Composable
internal fun AveragePriceList(
    ledger: Ledger?,
    latestPrices: Map<String, Pair<LocalDate, Double>>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    source: @Composable () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf<LedgerPage?>(null) }
    val position = ledger?.positions?.find { it.ticker == selected }
    val shownPage = page.takeIf { ledger != null }
    BackHandler(enabled = position != null || shownPage != null) {
        selected = null
        page = null
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            ledger != null && position != null -> stockItems(ledger, position, latestPrices[position.ticker], today) { selected = null }
            ledger != null && shownPage != null -> pageItems(ledger, shownPage) { page = null }
            else -> {
                item {
                    SectionCard(tr("Average price")) {
                        if (ledger == null || ledger.movements.isEmpty()) {
                            Text(tr("Sync or import carteira.db to see your average prices and what you paid over time."))
                        } else {
                            UpdatedOn(ledger)
                        }
                        Text(referenceOnly(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        source()
                    }
                }
                if (ledger != null && ledger.movements.isNotEmpty()) {
                    item {
                        SectionCard(tr("Income tax")) {
                            listOf(
                                LedgerPage.YEARS to tr("Position on 31/12 (Bens e Direitos)"),
                                LedgerPage.DIVIDENDS to tr("Dividends by year"),
                                LedgerPage.MONTHS to tr("Monthly sales report"),
                                LedgerPage.QUALITY to tr("Data quality"),
                            ).forEach { (target, label) ->
                                OutlinedButton(onClick = { page = target }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                            }
                        }
                    }
                }
                items(ledger?.positions.orEmpty(), key = { it.ticker }) { stock -> StockCard(stock, latestPrices[stock.ticker]) { selected = stock.ticker } }
            }
        }
    }
}

private fun referenceOnly() =
    tr("Data for reference. The proof of the cost is the brokerage note. Confirm with an accountant or at the Receita Federal's NAF.")

/** One stock: what it is worth to you now, what you paid over time, and its year-end positions and dividends. */
private fun LazyListScope.stockItems(ledger: Ledger, position: Position, latest: Pair<LocalDate, Double>?, today: LocalDate, onBack: () -> Unit) {
    val movements = ledger.movements.filter { it.ticker == position.ticker }
    item { StockHeader(position, onBack) }
    item {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) { PriceComparison(position.average, latest, ::price) }
        }
    }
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
    val auctions = ledger.auctions.filter { it.ticker == position.ticker }
    if (auctions.isNotEmpty()) item { AuctionsCard(auctions) }
    val years = ledger.yearPositions.filter { it.ticker == position.ticker }
    if (years.isNotEmpty()) item { YearPositionsCard(years) }
    val paid = ledger.dividendYears.filter { it.ticker == position.ticker }
    if (paid.isNotEmpty()) {
        item {
            SectionCard(tr("Dividends by year")) {
                paid.asReversed().forEachIndexed { index, year ->
                    if (index > 0) HorizontalDivider()
                    DividendRows(year, year.year.toString())
                }
            }
        }
    }
}

private fun LazyListScope.pageItems(ledger: Ledger, page: LedgerPage, onBack: () -> Unit) {
    val title = when (page) {
        LedgerPage.YEARS -> tr("Position on 31/12 (Bens e Direitos)")
        LedgerPage.DIVIDENDS -> tr("Dividends by year")
        LedgerPage.MONTHS -> tr("Monthly sales report")
        LedgerPage.QUALITY -> tr("Data quality")
    }
    item { PageHeader(title, onBack) }
    item { UpdatedOn(ledger) }
    when (page) {
        LedgerPage.YEARS -> {
            item { Text(referenceOnly(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            ledger.yearPositions.groupBy { it.year }.toSortedMap(reverseOrder()).forEach { (_, positions) ->
                val first = positions.first()
                item {
                    SectionCard(yearTitle(first)) {
                        positions.forEachIndexed { index, year ->
                            if (index > 0) HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${year.ticker} · ${year.company ?: "—"}", style = MaterialTheme.typography.titleSmall)
                                Text(yearLine(year), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
        LedgerPage.DIVIDENDS -> ledger.dividendYears.groupBy { it.year }.toSortedMap(reverseOrder()).forEach { (year, stocks) ->
            item {
                SectionCard(year.toString()) {
                    stocks.forEachIndexed { index, stock ->
                        if (index > 0) HorizontalDivider()
                        DividendRows(stock, stock.ticker)
                    }
                }
            }
        }
        LedgerPage.MONTHS -> {
            item {
                Text(
                    tr("For reference. The app neither issues nor pays a DARF and declares nothing. The due date is estimated (last business day of the following month): check the Receita's calendar. Confirm the R$ 20 thousand exemption and the report (no losses of earlier months are offset; fractions sold at auction count as sales, to be safe) with an accountant or at the NAF."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (ledger.months.isEmpty()) item { Text(tr("No sales yet.")) }
            items(ledger.months, key = { it.month }) { month -> MonthCard(month) }
        }
        LedgerPage.QUALITY -> {
            item {
                SectionCard(tr("Positions against B3")) {
                    if (ledger.positionChecks.isEmpty()) Text(tr("Every position matches B3's reports."), style = MaterialTheme.typography.bodyMedium)
                    ledger.positionChecks.forEach { check ->
                        Text(
                            tr("%s · %s: calculated %s, B3 %s, difference %s").format(
                                check.reference.format(dayFormat), check.ticker, quantity(check.calculated), quantity(check.b3), quantity(check.difference),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        tr("Differences of hundredths in stocks with fractions are expected: B3 shows fractions truncated. B3's figures are for reference."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                SectionCard(tr("Dividends against B3")) {
                    ledger.dividendChecks.forEach { check ->
                        Text(
                            if (check.reported == null) tr("%s: database R$ %s · no B3 report").format(monthLabel(check.month), money(check.inDatabase))
                            else tr("%s: database R$ %s · B3 R$ %s · difference %s").format(
                                monthLabel(check.month), money(check.inDatabase), money(check.reported), check.difference?.let { "R$ " + money(it) } ?: "—",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back")) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
    }
}

/** A month of sales: whether it is exempt, and a DARF warning in words, not only in color. */
@Composable
private fun MonthCard(month: MonthReport) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(monthLabel(month.month), style = MaterialTheme.typography.titleMedium)
            Text(tr("sales R$ %s · gain or loss R$ %s").format(money(month.sales), money(month.gain)), style = MaterialTheme.typography.bodyMedium)
            Text(tr(if (month.exempt) "sales up to R$ 20 thousand: exempt" else "sales above R$ 20 thousand"), style = MaterialTheme.typography.bodySmall)
            if (month.dayTrade) Text(tr("day trade"), style = MaterialTheme.typography.bodySmall)
            if (month.darfDue) {
                Text(
                    tr("DARF code %s may be due; due on %s").format(month.darfCode ?: "—", month.darfDueOn?.format(dayFormat) ?: "—"),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            month.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Cash received for fractions sold at auction: no shares change hands here, the fraction already left. */
@Composable
private fun AuctionsCard(auctions: List<FractionAuction>) {
    SectionCard(tr("Cash from fractions sold at auction")) {
        auctions.forEach { auction ->
            Text(
                tr("%s: %s shares · received R$ %s · cost removed %s · result %s").format(
                    auction.date.format(dayFormat), quantity(auction.quantity), money(auction.received),
                    auction.costRemoved?.let { "R$ " + money(it) } ?: "—", auction.result?.let { "R$ " + money(it) } ?: "—",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun monthLabel(month: String) = month.substring(5, 7) + "/" + month.substring(0, 4)

private fun yearTitle(year: YearPosition) =
    if (year.partial) tr("Until %s (year not over)").format(year.until.format(dayFormat)) else year.until.format(dayFormat)

private fun yearLine(year: YearPosition) =
    tr("%s shares · cost R$ %s").format(quantity(year.shares), money(year.cost)) + " · " + tr("average %s").format(year.average?.let(::price) ?: "—")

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
        tr("Data updated on %s · last order on %s").format(ledger.updatedOn?.format(dayFormat) ?: "—", ledger.lastOrderOn?.format(dayFormat) ?: "—") +
            "\n" + tr("Database version %d").format(ledger.version),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun StockCard(position: Position, latest: Pair<LocalDate, Double>?, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(position.ticker, style = MaterialTheme.typography.titleMedium)
                Text(position.company ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PriceComparison(position.average, latest) { "R$ " + money(it) }
            Text(holding(position), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StockHeader(position: Position, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back")) }
        Column(Modifier.weight(1f)) {
            Text(position.ticker, style = MaterialTheme.typography.titleLarge)
            Text(position.company ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(holding(position), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** What you paid on average beside the latest market price, and in words how far apart they are. */
@Composable
private fun PriceComparison(average: Double?, latest: Pair<LocalDate, Double>?, formatAverage: (Double) -> String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            average?.let { LabeledPrice(tr("Average price"), formatAverage(it), Modifier.weight(1f)) }
            LabeledPrice(
                tr("Latest price") + (latest?.let { (date, _) -> " · " + date.format(shortDayFormat) } ?: ""),
                latest?.let { (_, close) -> "R$ " + money(close) } ?: "–",
                Modifier.weight(1f),
            )
        }
        if (average != null && latest != null) {
            val difference = latest.second / average - 1
            val above = difference >= 0
            val onLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
            Text(
                (if (above) "▲ " else "▼ ") + tr(if (above) "%s above your average price" else "%s below your average price").format(abs(difference).percent(1)),
                style = MaterialTheme.typography.labelLarge,
                color = if (!above) MaterialTheme.colorScheme.error else if (onLight) Green900 else Green500,
            )
        }
    }
}

@Composable
private fun LabeledPrice(label: String, value: String, modifier: Modifier) {
    // Read out as one: the price with its label.
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

private fun holding(position: Position) =
    if (position.shares > 0) tr("%s shares · cost R$ %s").format(quantity(position.shares), money(position.cost))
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
            // Without a note there are no fees, and the cost is the total.
            movement.fees?.takeIf { movement.proven == true }?.let { tr("fees R$ %s").format(money(it)) },
            movement.cost?.takeIf { movement.proven == true }?.let {
                tr(if (movement.type == MovementType.SELL) "net R$ %s" else "cost R$ %s").format(money(it))
            },
            movement.factor,
            movement.bonusCost?.let { tr("assigned cost R$ %s per share").format(money(it)) },
            movement.costRemoved?.let { tr("cost removed R$ %s").format(money(it)) },
            movement.result?.let { tr("result R$ %s").format(money(it)) },
            movement.averageAfter?.let { tr("average after %s").format(price(it)) },
        )
        Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        movement.document?.let { Text(tr("notice: %s").format(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        movement.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        movement.noteLink?.let { link ->
            val opener = LocalUriHandler.current
            TextButton(onClick = { runCatching { opener.openUri(link) } }) { Text(tr("Open the brokerage note")) }
        }
    }
}

/** What was held on 31/12 of each year, at cost, for Bens e Direitos; the year going on ends at the last movement. */
@Composable
private fun YearPositionsCard(years: List<YearPosition>) {
    SectionCard(tr("Position at the end of each year")) {
        years.asReversed().forEachIndexed { index, year ->
            if (index > 0) HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(yearTitle(year), style = MaterialTheme.typography.titleSmall)
                Text(yearLine(year), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** One stock's payments in one year, under [title]; a figure B3 didn't report shows as a dash, not as zero. */
@Composable
private fun DividendRows(year: DividendYear, title: String) {
    fun amount(value: Double?) = value?.let { "R$ " + money(it) } ?: "—"
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            tr(if (year.count == 1) "%s · %s in %d payment" else "%s · %s in %d payments").format(title, amount(year.total), year.count),
            style = MaterialTheme.typography.titleSmall,
        )
        listOf(
            tr("Dividends") to year.dividends,
            tr("JCP, net") to year.jcpNet,
            tr("JCP, gross") to year.jcpGross,
            tr("JCP, tax withheld") to year.jcpWithheld,
            tr("Income from funds") to year.income,
            tr("Other") to year.other,
        ).forEach { (label, value) ->
            // Read out as one: the amount with its label.
            Row(Modifier.semantics(mergeDescendants = true) {}) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text(amount(value), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** An average price, with 4 decimals. */
private fun price(value: Double) = "R$ " + "%,.4f".format(value)

/** Whole shares without decimals, fractions with up to 2. */
private fun quantity(value: Double): String {
    val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_EVEN)
    return if (rounded.stripTrailingZeros().scale() <= 0) "%,.0f".format(rounded) else "%,.2f".format(rounded)
}
