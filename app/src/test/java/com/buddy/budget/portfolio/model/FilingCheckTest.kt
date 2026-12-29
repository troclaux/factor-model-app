package com.buddy.budget.portfolio.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Invented companies, one for each way real filings differ. Amounts are in R$. */
class FilingCheckTest {

    private val september = "2026-09-30"

    /** Equity 1000, revenue 400 and profit 100 in the last 12 months. */
    private fun stock(equity: Double = 1000.0, revenue: Double? = 400.0, profit: Double = 100.0) = StockFundamentals(
        "GOOD3", 10.0, 0.05, 0.5, 0.1, 0.2, roe = profit / equity, roic = 0.1, netDebtToEquity = 0.5, equity = equity,
        marketCap = 2000.0, liquidity = 5e6, priceToSales = revenue?.let { 2000.0 / it },
    )

    private fun income(filedFor: String, start: String, end: String, revenue: Double, profit: Double, consolidated: Boolean = true) = listOf(
        FiledLine(filedFor, start, end, consolidated, "3.01", "Receita de Venda de Bens e/ou Serviços", revenue),
        FiledLine(filedFor, start, end, consolidated, "3.11", "Lucro/Prejuízo Consolidado do Período", profit),
        FiledLine(filedFor, start, end, consolidated, "3.11.01", "Atribuído a Sócios da Empresa Controladora", 0.0),
    )

    private fun balance(date: String, equity: Double, minority: Double = 0.0, consolidated: Boolean = true) = listOf(
        FiledLine(date, null, date, consolidated, "2.03", "Patrimônio Líquido Consolidado", equity),
        FiledLine(date, null, date, consolidated, "2.03.09", "Participação dos Acionistas Não Controladores", minority),
    )

    /** 300 this year so far + 380 last year − 280 in the same months = 400, and 80 + 90 − 70 = 100. */
    private fun filings(consolidated: Boolean = true) =
        income(september, "2026-01-01", september, 300.0, 80.0, consolidated) +
            income(september, "2026-07-01", september, 110.0, 30.0, consolidated) +
            income("2025-12-31", "2025-01-01", "2025-12-31", 380.0, 90.0, consolidated) +
            income("2025-09-30", "2025-01-01", "2025-09-30", 280.0, 70.0, consolidated)

    private fun check(stock: StockFundamentals, lines: List<FiledLine>) = FilingChecker.check("GOOD3.SA", stock, lines)

    @Test
    fun matchingFiguresRaiseNothing() {
        assertEquals(FilingCheck("GOOD3.SA"), check(stock(), filings() + balance(september, 1000.0)))
    }

    @Test
    fun allowsTenPercentAndWarnsBeyondIt() {
        val lines = filings() + balance(september, 1000.0)
        assertEquals(emptyList<FilingWarning>(), check(stock(revenue = 436.0, profit = 109.0), lines).warnings)
        val warnings = check(stock(revenue = 460.0, profit = 88.0), lines).warnings
        assertEquals(listOf(FilingFigure.REVENUE, FilingFigure.PROFIT), warnings.map { it.figure })
        assertEquals(400.0, warnings[0].filed, 1e-6)
        assertEquals(0.15, warnings[0].gap, 1e-6)
        assertEquals(-0.12, warnings[1].gap, 1e-6)
    }

    @Test
    fun warnsAboutEquity() {
        assertEquals(FilingFigure.EQUITY, check(stock(equity = 1200.0), filings() + balance(september, 1000.0)).warnings.single().figure)
    }

    /** Like TIM in 2026: consolidated statements left at zero until this year, which Fundamentus adds up as real zeros. */
    @Test
    fun readsTheParentCompanyWhereConsolidatedIsZero() {
        val lines = income(september, "2026-01-01", september, 300.0, 80.0) +
            income("2025-12-31", "2025-01-01", "2025-12-31", 0.0, 0.0) +
            income("2025-12-31", "2025-01-01", "2025-12-31", 380.0, 90.0, consolidated = false) +
            income("2025-09-30", "2025-01-01", "2025-09-30", 0.0, 0.0) +
            income("2025-09-30", "2025-01-01", "2025-09-30", 280.0, 70.0, consolidated = false) +
            balance(september, 1000.0)
        assertEquals(emptyList<FilingWarning>(), check(stock(), lines).warnings)
        val wrong = check(stock(revenue = 20.0, profit = 10.0), lines).warnings
        assertEquals(listOf(400.0, 100.0), wrong.map { it.filed })
    }

    /** Like Santander: Fundamentus follows the parent company, whose equity differs from the consolidated one. */
    @Test
    fun acceptsEitherKindOfStatement() {
        val lines = filings() + filings(consolidated = false) + balance(september, 1300.0) + balance(september, 1000.0, consolidated = false)
        assertEquals(emptyList<FilingWarning>(), check(stock(), lines).warnings)
    }

    @Test
    fun leavesMinorityShareholdersOut() {
        assertEquals(emptyList<FilingWarning>(), check(stock(), filings() + balance(september, 1500.0, minority = 500.0)).warnings)
    }

    /** Like Embraer: an account inside equity also names the minority shareholders. */
    @Test
    fun leavesOutOnlyTheMinorityPartOfEquity() {
        val dealings = FiledLine(september, null, september, true, "2.03.02.08", "Resultado nas operações com acionistas não controladores", 100.0)
        assertEquals(emptyList<FilingWarning>(), check(stock(), filings() + dealings + balance(september, 1500.0, minority = 500.0)).warnings)
    }

    /** Sold businesses are taken out of last year's months in this year's document, but not out of the full year. */
    @Test
    fun usesLastYearAsFirstFiled() {
        val restated = income(september, "2025-01-01", "2025-09-30", 100.0, 20.0)
        assertEquals(emptyList<FilingWarning>(), check(stock(), restated + filings() + balance(september, 1000.0)).warnings)
    }

    @Test
    fun followsAFiscalYearThatEndsInMarch() {
        val lines = income(september, "2026-04-01", september, 200.0, 50.0) +
            income("2026-03-31", "2025-04-01", "2026-03-31", 390.0, 95.0) +
            income("2025-09-30", "2025-04-01", "2025-09-30", 190.0, 45.0) +
            balance(september, 1000.0)
        assertEquals(FilingCheck("GOOD3.SA"), check(stock(), lines))
    }

    @Test
    fun takesAFullYearAsItIs() {
        val lines = income("2025-12-31", "2025-01-01", "2025-12-31", 400.0, 100.0) + balance("2025-12-31", 1000.0)
        assertEquals(FilingCheck("GOOD3.SA"), check(stock(), lines))
    }

    @Test
    fun saysWhenFundamentusIsAQuarterBehind() {
        val lines = income("2026-06-30", "2026-01-01", "2026-06-30", 200.0, 55.0) +
            income("2025-12-31", "2025-01-01", "2025-12-31", 380.0, 90.0) +
            income("2025-06-30", "2025-01-01", "2025-06-30", 180.0, 45.0) +
            income(september, "2026-01-01", september, 900.0, 300.0) +
            balance("2026-06-30", 1000.0) + balance(september, 1050.0)
        val check = check(stock(), lines)
        assertEquals(emptyList<FilingWarning>(), check.warnings)
        assertEquals(LocalDate.of(2026, 6, 30) to LocalDate.of(2026, 9, 30), check.behind)
    }

    @Test
    fun measuresTinyProfitsAgainstEquity() {
        // 2% of equity is 20, so 1 against 2 is a gap of 5%, not 50%.
        val lines = income("2025-12-31", "2025-01-01", "2025-12-31", 400.0, 2.0) + balance("2025-12-31", 1000.0)
        assertEquals(emptyList<FilingWarning>(), check(stock(profit = 1.0), lines).warnings)
        assertEquals(1, check(stock(profit = -10.0), lines).warnings.size)
    }

    @Test
    fun saysWhatCouldNotBeCompared() {
        assertEquals(FilingFigure.entries, check(stock(), emptyList()).notCompared)
        assertEquals(listOf(FilingFigure.REVENUE), check(stock(revenue = null), filings() + balance(september, 1000.0)).notCompared)
    }

    @Test
    fun describesEveryOutcome() {
        val warning = FilingWarning(FilingFigure.REVENUE, 1.138e9, 27.761e9, -0.959)
        assertEquals(
            listOf("TIMS3.SA · 12-month revenue: Fundamentus R$ ${"%,d".format(1138)} mn, CVM R$ ${"%,d".format(27761)} mn (-96%)"),
            FilingReport.warnings(FilingResults(listOf(FilingCheck("TIMS3.SA", listOf(warning))))),
        )
        assertTrue(FilingReport.notes(FilingResults(listOf(FilingCheck("TIMS3.SA", listOf(warning))))).single().contains("more than 10% away"))
        assertTrue(FilingReport.notes(FilingResults(listOf(FilingCheck("GOOD3.SA")))).single().contains("within 10%"))
        assertTrue(FilingReport.notes(null).single().startsWith("Comparing"))
        assertEquals("Nothing was compared: HTTP 500", FilingReport.notes(FilingResults(emptyList(), "HTTP 500")).single())
        assertTrue(FilingReport.notes(FilingResults(listOf(FilingCheck("CSNA3.SA", notCompared = FilingFigure.entries)))).single().startsWith("CSNA3.SA: not compared"))
    }
}
