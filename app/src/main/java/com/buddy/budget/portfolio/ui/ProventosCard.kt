package com.buddy.budget.portfolio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.buddy.budget.i18n.tr
import com.buddy.budget.portfolio.model.B3Ticker
import com.buddy.budget.portfolio.model.Provento
import com.buddy.budget.portfolio.model.ProventoLog
import com.buddy.budget.portfolio.model.ProventoWarning
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFormat = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Proventos B3 listed or changed since they were last marked as seen, and what could not be checked. */
@Composable
fun ProventosCard(log: ProventoLog, tickers: Collection<String>, checking: Boolean, onCheck: () -> Unit, onSeen: () -> Unit) {
    val (changed, new) = log.warnings.partition { it.previous != null }
    SectionCard(if (log.warnings.isEmpty()) tr("Proventos") else tr("Proventos: %d new, %d changed").format(new.size, changed.size)) {
        if (log.warnings.isEmpty() && log.checkedAt != null) Text(tr("Nothing new since the last check."), style = MaterialTheme.typography.bodyMedium)
        new.forEach { WarningText(it) }
        if (changed.isNotEmpty()) Text(tr("Changed"), style = MaterialTheme.typography.titleSmall)
        changed.forEach { WarningText(it) }
        if (log.warnings.isNotEmpty()) Button(onClick = onSeen, modifier = Modifier.fillMaxWidth()) { Text(tr("Mark as seen")) }

        log.errors.forEach { (issuer, reason) ->
            Text(tr("Could not check %s: %s").format(issuer, reason), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        val unsupported = tickers.filter { B3Ticker.parse(it) == null }
        if (unsupported.isNotEmpty()) Note(tr("Not checked, as they aren't B3 stocks, units, funds or BDRs: %s").format(unsupported.joinToString { shortTicker(it) }))
        log.checkedAt?.let { Note(tr("Checked on %s at %s").format(it.format(dayFormat), "%tR".format(it))) }
        Note(tr("From B3, which lists a provento only after the last day to buy with the right to it. Amounts are per share, before the tax on JCP."))
        OutlinedButton(onClick = onCheck, enabled = !checking, modifier = Modifier.fillMaxWidth()) {
            if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(tr("Check now"))
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun WarningText(warning: ProventoWarning) {
    val provento = warning.provento
    Column {
        Text("${warning.ticker} · ${provento.typeLabel} · R$ ${amount(provento.grossAmount)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
        Text(
            tr("Last day with the right %s · ex-date %s").format(day(provento.lastDayWithRight), day(provento.exDate)) + "\n" +
                tr("Approved %s · payment %s").format(day(provento.approvedOn), day(provento.paidOn)),
            style = MaterialTheme.typography.bodyMedium,
        )
        warning.previous?.let { Text(tr("Before: %s").format(before(it, provento)), style = MaterialTheme.typography.bodyMedium) }
    }
}

/** The earlier amount and payment date, whichever changed. */
private fun before(previous: Provento, provento: Provento) = listOfNotNull(
    "R$ ${amount(previous.grossAmount)}".takeIf { previous.grossAmount != provento.grossAmount },
    tr("payment %s").format(day(previous.paidOn)).takeIf { previous.paidOn != provento.paidOn },
).joinToString(" · ")

private fun day(date: LocalDate?) = date?.format(dayFormat) ?: tr("no date yet")

/** Every decimal B3 gives, and at least the cents. */
private fun amount(value: BigDecimal) = "%,.${value.scale().coerceAtLeast(2)}f".format(value)
