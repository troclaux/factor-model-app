package com.buddy.budget.portfolio.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.i18n.Language
import com.buddy.budget.portfolio.data.DriveLink
import com.buddy.budget.portfolio.data.LedgerFixture
import com.buddy.budget.portfolio.data.LedgerRepository
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.Movement
import com.buddy.budget.portfolio.model.MovementType
import com.buddy.budget.portfolio.model.Position
import com.buddy.budget.ui.theme.BuddyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w393dp-h1500dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AveragePriceContentTest {

    @get:Rule
    val folder = TemporaryFolder()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val systemLocale = Locale.getDefault()

    @Before
    fun inPortuguese() {
        Locale.setDefault(Locale("pt", "BR"))
        AppLanguage.current = Language.PT
    }

    @After
    fun restoreLanguage() {
        Locale.setDefault(systemLocale)
        AppLanguage.current = Language.EN
    }

    private fun show(ledger: Ledger?, link: DriveLink = DriveLink(), error: String? = null, latestPrices: Map<String, Pair<LocalDate, Double>> = emptyMap()) = compose.setContent {
        BuddyTheme { Surface { AveragePriceList(ledger, latestPrices, today = LocalDate.of(2026, 12, 14)) { DriveSync(link, syncing = false, error, {}, { true }) } } }
    }

    private fun shoot(name: String) = System.getenv("SHOTS")?.let { directory ->
        compose.waitForIdle()
        compose.runOnUiThread {
            val view = compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File(directory, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun fixture() = LedgerRepository(File(folder.root, "carteira.db")).import(LedgerFixture.create(File(folder.root, "original.db")).inputStream())

    private fun scrollTo(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text, substring = true))

    @Test
    fun showsAveragesAndOneStocksHistory() {
        show(fixture())
        compose.onNodeWithText("Dados atualizados em 12/12/2026 · última ordem em 05/12/2026\nVersão do banco 6").assertIsDisplayed()
        compose.onNodeWithText("Dados para consulta. A prova do custo é a nota de corretagem. Confirme com um contador ou no NAF da Receita Federal.").assertIsDisplayed()
        compose.onNodeWithText("R$ 20,00").assertIsDisplayed() // EFGH3, bought again after selling out.
        compose.onNodeWithText("59,60 ações · custo R$ 281,75").assertIsDisplayed()
        scrollTo("Sem posição hoje")
        compose.onNodeWithText("—").assertIsDisplayed() // MNOP3 has no company name.
        compose.onNodeWithText("Sem posição hoje").assertIsDisplayed()
        shoot("list")

        scrollTo("ABCD3")
        compose.onNodeWithText("ABCD3").performClick()
        compose.onNodeWithText("R$ 4,7273").assertIsDisplayed()
        scrollTo("1:5")
        compose.onNode(hasText("1:5", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("aviso: Aviso aos acionistas 1").assertIsDisplayed()
        assertEquals(0, compose.onAllNodes(hasText("comprovada", substring = true)).fetchSemanticsNodes().size)
        compose.onNode(hasText("custo baixado R$ 236,36 · resultado R$ 63,64", substring = true)).assertIsDisplayed()
        shoot("detail")

        scrollTo("recebido R$ 2,50")
        compose.onNodeWithText("20/02/2026: 0,40 ações · recebido R$ 2,50 · custo baixado R$ 1,89 · resultado R$ 0,61").assertIsDisplayed()
        scrollTo("Até 05/12/2026 (ano em curso)")
        compose.onNodeWithText("22 ações · custo R$ 520,00 · preço médio R$ 23,6364").assertIsDisplayed()
        scrollTo("IR retido do JCP")
        compose.onNodeWithText("2026 · R$ 11,75 em 2 pagamentos").assertIsDisplayed()
        // B3 reports only the net amount of JCP: gross and tax are unknown, not zero.
        listOf("Dividendos" to "R$ 3,25", "JCP líquido" to "R$ 8,50", "JCP bruto" to "—", "IR retido do JCP" to "—", "Rendimentos" to "—").forEach { (label, value) ->
            compose.onAllNodes(hasText(label) and hasText(value)).onFirst().assertIsDisplayed() // Both years lack JCP gross and tax.
        }
        shoot("dividends")

        back()
        compose.onNodeWithText("EFGH3").assertIsDisplayed()
    }

    @Test
    fun comparesTheLatestPriceWithTheAverage() {
        val day = LocalDate.of(2026, 12, 11)
        show(fixture(), latestPrices = mapOf("ABCD3" to (day to 7.5), "EFGH3" to (day to 15.0), "IJKL3" to (day to 9.0)))
        compose.onNodeWithText("R$ 7,50").assertIsDisplayed()
        compose.onNodeWithText("▲ 58,7% acima do seu preço médio").assertIsDisplayed()
        compose.onNodeWithText("▼ 25,0% abaixo do seu preço médio").assertIsDisplayed()
        compose.onNodeWithText("Último preço").assertIsDisplayed() // MNOP3 has none yet, so nothing to compare.
        scrollTo("Sem posição hoje")
        compose.onNodeWithText("R$ 9,00").assertIsDisplayed() // IJKL3 was sold: a price, but no average.
        assertEquals(2, compose.onAllNodes(hasText("do seu preço médio", substring = true)).fetchSemanticsNodes().size)
        shoot("latest")
        compose.onNodeWithText("ABCD3").performClick()
        compose.onNodeWithText("R$ 4,7273").assertIsDisplayed()
        compose.onNodeWithText("Último preço · 11/12").assertIsDisplayed()
        compose.onNodeWithText("▲ 58,7% acima do seu preço médio").assertIsDisplayed()
        shoot("latest_detail")
    }

    @Test
    @Config(qualifiers = "+night")
    fun comparesPricesInTheDarkTheme() {
        val day = LocalDate.of(2026, 12, 11)
        show(fixture(), latestPrices = mapOf("ABCD3" to (day to 7.5), "EFGH3" to (day to 15.0)))
        compose.onNodeWithText("▲ 58,7% acima do seu preço médio").assertIsDisplayed()
        shoot("latest_dark")
    }

    private fun back() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Voltar"))
        compose.onNodeWithContentDescription("Voltar").performClick()
    }

    @Test
    fun showsTheFeesOfOrdersWithANoteAndTheDatabasesWarnings() {
        show(fixture())
        compose.onNodeWithText("MNOP3").performClick()
        scrollTo("taxas R$ 0,84")
        compose.onNode(hasText("taxas R$ 0,84 · custo R$ 600,84", substring = true)).assertIsDisplayed()
        compose.onNode(hasText("taxas R$ 0,56 · líquido R$ 399,44", substring = true)).assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("Abrir a nota de corretagem").fetchSemanticsNodes().size)

        back()
        scrollTo("IJKL3")
        compose.onNodeWithText("IJKL3").performClick()
        scrollTo("Observação inventada")
        compose.onNodeWithText("Observação inventada para o teste").assertIsDisplayed()
    }

    @Test
    fun showsTheMonthlyReportWithItsWarning() {
        show(fixture())
        compose.onNodeWithText("Apuração mensal").performClick()
        compose.onNode(hasText("Informativo. O app não gera nem paga DARF", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("12/2026").assertIsDisplayed()
        scrollTo("04/2026")
        compose.onNodeWithText("day trade").assertIsDisplayed()
        compose.onNodeWithText("DARF código 6015 pode ser devido; vence em 29/05/2026").assertIsDisplayed()
        scrollTo("06/2024")
        // In words, not only in color.
        compose.onNodeWithText("DARF código 6015 pode ser devido; vence em 31/07/2024").assertIsDisplayed()
        compose.onNodeWithText("vendas acima de R$ 20 mil").assertIsDisplayed()
        compose.onNodeWithText("vendas R$ 25.000,00 · ganho ou perda R$ 5.000,00").assertIsDisplayed()
        shoot("months")
    }

    @Test
    fun showsYearEndPositionsDividendsAndChecksForTheWholePortfolio() {
        show(fixture())
        compose.onNodeWithText("Posição em 31/12 (Bens e Direitos)").performClick()
        compose.onNodeWithText("Até 05/12/2026 (ano em curso)").assertIsDisplayed()
        compose.onNodeWithText("MNOP3 · —").assertIsDisplayed()
        scrollTo("31/12/2025")
        compose.onNodeWithText("22 ações · custo R$ 520,00 · preço médio R$ 23,6364").assertIsDisplayed()
        back()

        compose.onNodeWithText("Proventos por ano").performClick()
        compose.onNodeWithText("ABCD3 · R$ 11,75 em 2 pagamentos").assertIsDisplayed()
        back()

        compose.onNodeWithText("Qualidade dos dados").performClick()
        compose.onNodeWithText("28/02/2026 · ABCD3: calculado 109,60, B3 109,59, diferença 0,01").assertIsDisplayed()
        compose.onNodeWithText("03/2026: banco R$ 8,50 · sem relatório B3").assertIsDisplayed()
        compose.onNodeWithText("11/2025: banco R$ 5,00 · B3 R$ 5,00 · diferença R$ 0,00").assertIsDisplayed()
        shoot("quality")
    }

    @Test
    fun pressingADotShowsItsPurchase() {
        show(fixture())
        compose.onNodeWithText("ABCD3").performClick()
        val hint = "Toque em um ponto, ou deslize o dedo pelo gráfico, para ver o preço e a quantidade de uma compra."
        val first = "03/02/2025\nR$ 20,00 por ação · quantidade 10"
        val second = "12/08/2025\nR$ 30,00 por ação · quantidade 10"
        compose.onNodeWithText(hint).assertIsDisplayed()
        val chart = compose.onNodeWithTag("averagePriceChart")
        // The first purchase is at the left edge of the plot, at 20 of a scale that goes up to 33.
        fun firstDot(height: Int, density: Float) = Offset(48 * density, height - 24 * density - 20f / 33f * (height - 42 * density))

        chart.performTouchInput { down(firstDot(height, density) + Offset(5f, 5f)); up() }
        compose.onNodeWithText(first).assertIsDisplayed()
        shoot("purchase")

        // Far from every dot.
        chart.performTouchInput { down(Offset(width * 0.9f, height * 0.5f)); up() }
        compose.onNodeWithText(hint).assertIsDisplayed()

        // Holding shows it before the finger is lifted.
        chart.performTouchInput { down(firstDot(height, density)); advanceEventTime(1000); move() }
        compose.onNodeWithText(first).assertIsDisplayed()
        chart.performTouchInput { up() }
        compose.onNodeWithText(first).assertIsDisplayed()

        chart.performTouchInput { down(Offset(width * 0.2f, height * 0.5f)); moveTo(Offset(width * 0.6f, height * 0.5f)); moveTo(Offset(width * 0.7f, height * 0.5f)); up() }
        compose.onNodeWithText(second).assertIsDisplayed()
    }

    @Test
    fun purchasesOfTheSameDayAreShownTogether() {
        val day = LocalDate.of(2026, 1, 5)
        fun purchase(quantity: Double, price: Double) =
            Movement("ABCD3", null, day, MovementType.BUY, quantity, price, quantity * price, quantity * price, quantity, quantity * price, price, null, false, null, null)
        show(Ledger(listOf(purchase(100.0, 20.0), purchase(7.0, 20.1)), listOf(Position("ABCD3", null, 107.0, 2140.7, 20.0)), day, day, 6))
        compose.onNodeWithText("ABCD3").performClick()
        compose.onNodeWithTag("averagePriceChart").performTouchInput { down(Offset(width * 0.3f, height * 0.5f)); moveTo(Offset(width * 0.5f, height * 0.5f)); moveTo(Offset(width * 0.6f, height * 0.5f)); up() }
        compose.onNodeWithText("05/01/2026\nR$ 20,00 por ação · quantidade 100\nR$ 20,10 por ação · quantidade 7").assertIsDisplayed()
    }

    @Test
    fun aFailedSyncKeepsTheDataAndTheLastSyncsDate() {
        show(fixture(), DriveLink("folder-123", "2026-12-14T20:31:05"), error = "Sem conexão com o Google Drive.")
        compose.onNodeWithText("Última sincronização com o Google Drive em 14/12/2026 20:31").assertIsDisplayed()
        compose.onNodeWithText("A última sincronização falhou: Sem conexão com o Google Drive.").assertIsDisplayed()
        compose.onNodeWithText("ABCD3").assertIsDisplayed()
        shoot("sync")
    }

    @Test
    fun asksForTheFileWhenThereIsNone() {
        show(null)
        compose.onNodeWithText("Sincronize ou importe o carteira.db para ver seus preços médios e quanto você pagou ao longo do tempo.").assertIsDisplayed()
    }
}
