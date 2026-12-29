package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.tr
import kotlin.math.roundToInt

/** [FilingResults] in words, the same on the screen and in both reports. */
object FilingReport {

    private val margin = (FilingChecker.MARGIN * 100).roundToInt()

    fun title() = tr("Check against CVM filings")

    fun warnings(filings: FilingResults?): List<String> = filings?.checks.orEmpty().flatMap { check ->
        check.warnings.map {
            tr("%s · %s: Fundamentus R$ %s mn, CVM R$ %s mn (%s)").format(check.ticker, it.figure.label, millions(it.fundamentus), millions(it.filed), gap(it.gap))
        }
    }

    /** What the warnings mean and what could not be compared, or that all is well. */
    fun notes(filings: FilingResults?): List<String> {
        if (filings == null) return listOf(tr("Comparing equity, revenue and profit with the companies' filings…"))
        if (filings.error != null) return listOf(tr("Nothing was compared: %s").format(filings.error))
        return buildList {
            if (filings.checks.any { it.warnings.isNotEmpty() }) {
                add(tr("These figures are more than %d%% away from what the company filed, so the stock's scores may be wrong. The orders were not changed.").format(margin))
            } else if (filings.checks.any { it.notCompared.size < FilingFigure.entries.size }) {
                add(tr("Everything compared is within %d%% of the companies' filings.").format(margin))
            }
            filings.checks.forEach { check ->
                check.behind?.let { (shown, filed) ->
                    add(tr("%s: Fundamentus still shows the quarter ended %s; the one ended %s is already filed.").format(check.ticker, shown, filed))
                }
                if (check.notCompared.size == FilingFigure.entries.size) add(tr("%s: not compared, no matching filing found at CVM.").format(check.ticker))
                else if (check.notCompared.isNotEmpty()) add(tr("%s: not compared: %s.").format(check.ticker, check.notCompared.joinToString { it.label.lowercase() }))
            }
        }
    }

    private fun millions(value: Double) = "%,.0f".format(value / 1e6)

    private fun gap(value: Double) = "%+.0f%%".format(value * 100)
}
