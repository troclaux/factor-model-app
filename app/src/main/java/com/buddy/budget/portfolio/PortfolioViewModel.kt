package com.buddy.budget.portfolio

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buddy.budget.portfolio.data.B3Proventos
import com.buddy.budget.portfolio.data.BancoCentral
import com.buddy.budget.portfolio.data.Cvm
import com.buddy.budget.portfolio.data.DownloadException
import com.buddy.budget.portfolio.data.DriveAuthorization
import com.buddy.budget.portfolio.data.DriveLink
import com.buddy.budget.portfolio.data.DriveLinkRepository
import com.buddy.budget.portfolio.data.DriveTokenRejected
import com.buddy.budget.portfolio.data.Fundamentus
import com.buddy.budget.portfolio.data.GoogleDrive
import com.buddy.budget.portfolio.data.LastAnalysisRepository
import com.buddy.budget.portfolio.data.LedgerRepository
import com.buddy.budget.portfolio.data.Pluggy
import com.buddy.budget.portfolio.data.PriceTable
import com.buddy.budget.portfolio.data.ProventoLogRepository
import com.buddy.budget.portfolio.data.SettingsRepository
import com.buddy.budget.portfolio.data.YahooFinance
import com.buddy.budget.portfolio.data.describe
import com.buddy.budget.portfolio.model.Analysis
import com.buddy.budget.portfolio.model.AnalysisResult
import com.buddy.budget.portfolio.model.B3Ticker
import com.buddy.budget.portfolio.model.FactorBacktest
import com.buddy.budget.portfolio.model.FactorComparison
import com.buddy.budget.portfolio.model.FactorDebug
import com.buddy.budget.portfolio.model.FactorModel
import com.buddy.budget.portfolio.model.FactorPlan
import com.buddy.budget.portfolio.model.Frequency
import com.buddy.budget.portfolio.model.InputMode
import com.buddy.budget.portfolio.model.Ledger
import com.buddy.budget.portfolio.model.MovementType
import com.buddy.budget.portfolio.model.PeriodMode
import com.buddy.budget.portfolio.model.PortfolioInput
import com.buddy.budget.portfolio.model.PortfolioSettings
import com.buddy.budget.portfolio.model.ProventoLog
import com.buddy.budget.portfolio.model.parseDate
import com.buddy.budget.portfolio.model.parseNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToLong
import com.buddy.budget.i18n.tr

class PortfolioViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        /** Filter with `adb logcat -s Portfolio`. */
        const val TAG = "Portfolio"
        const val IBOVESPA = "^BVSP"
    }

    private val repository = SettingsRepository(application)
    // Outside the files Android backs up to the cloud: the orders stay on this phone.
    private val ledgerRepository = LedgerRepository(File(application.noBackupFilesDir, "carteira.db"))
    private val driveLinkRepository = DriveLinkRepository(File(application.noBackupFilesDir, "drive_link.json"))
    private val driveAuthorization by lazy { DriveAuthorization(application) }
    private val googleDrive = GoogleDrive()
    private val cvm = Cvm(File(application.cacheDir, "cvm"))
    private val b3Proventos = B3Proventos()
    // Names the stocks held, so it stays on this phone as well.
    private val proventoLogRepository = ProventoLogRepository(File(application.noBackupFilesDir, "proventos.json"))
    private val lastAnalysisRepository = LastAnalysisRepository(File(application.filesDir, "last_analysis.json"))

    var settings by mutableStateOf(repository.load())
        private set
    var result by mutableStateOf<AnalysisResult?>(null)
        private set
    /** The settings the current result was computed with, for reporting the inputs. */
    var analyzedSettings by mutableStateOf<PortfolioSettings?>(null)
        private set
    var analyzedAt by mutableStateOf<LocalDateTime?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** What could not be downloaded, with everything needed to look into it. */
    var downloadFailure by mutableStateOf<String?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    /** Orders and average prices from the imported carteira.db; null until one is imported. */
    var ledger by mutableStateOf<Ledger?>(null)
        private set
    var importingLedger by mutableStateOf(false)
        private set
    /** The Drive folder carteira.db is synced from. */
    var driveLink by mutableStateOf(driveLinkRepository.load())
        private set
    var syncingLedger by mutableStateOf(false)
        private set
    /** Why the last sync failed; null when it worked. */
    var syncError by mutableStateOf<String?>(null)
        private set
    /** Google's consent screen, waiting to be opened. */
    var driveConsent by mutableStateOf<PendingIntent?>(null)
        private set
    /** Overview, Average price or Holdings. */
    var portfolioTab by mutableStateOf(0)
    /** Parameters or Results. */
    var capmTab by mutableStateOf(0)
    /** This month's amount for the Factors tab, as typed; not saved, so it starts at R$ 1000 each time the app opens. */
    var monthlyInvestment by mutableStateOf("1000")
    var factorPlan by mutableStateOf<FactorPlan?>(null)
        private set
    var factorPlannedAt by mutableStateOf<LocalDateTime?>(null)
        private set
    var calculatingFactors by mutableStateOf(false)
        private set
    var factorDebug by mutableStateOf<FactorDebug?>(null)
        private set
    var factorComparison by mutableStateOf<FactorComparison?>(null)
        private set
    var comparingFactors by mutableStateOf(false)
        private set
    /** Latest price by ticker for the Overview tab; a stock whose price failed is in [holdingPriceErrors] instead. */
    var holdingPrices by mutableStateOf<Map<String, Double>>(emptyMap())
        private set
    var holdingPriceErrors by mutableStateOf<Map<String, String>>(emptyMap())
        private set
    var holdingsPricedAt by mutableStateOf<LocalDateTime?>(null)
        private set
    var refreshingHoldings by mutableStateOf(false)
        private set
    /** When prices were last tried, even if that failed, so a failure is not retried in a loop. */
    private var holdingsTriedOn: LocalDate? = null
    /** Proventos of the stocks held, and the warnings not yet marked as seen. */
    var proventoLog by mutableStateOf(proventoLogRepository.load())
        private set
    var checkingProventos by mutableStateOf(false)
        private set
    /** Latest close, and its day, of the stocks in carteira.db, by ticker as the database names it. */
    var ledgerPrices by mutableStateOf<Map<String, Pair<LocalDate, Double>>>(emptyMap())
        private set
    /** Comparing the shown factor result with the companies' filings. */
    private var filingsJob: Job? = null
    /** The holdings and amount the shown factor result was calculated with. */
    private var factorInputs by mutableStateOf<Pair<Map<String, Double>, Double?>?>(null)

    /** Prices are only re-downloaded when the tickers, window or frequency change. */
    private var cachedKey: String? = null
    private var cachedPrices: PriceTable? = null

    init {
        restoreLastAnalysis()
        readLedger { load() }
    }

    /** Replaces the imported carteira.db with the one at [uri], which is only read. */
    fun importLedger(uri: Uri) = readLedger {
        getApplication<Application>().contentResolver.openInputStream(uri)!!.use { import(it) }
    }

    /** Syncs from the Drive folder in [text], a link or an id, from now on; blank stops syncing. False when it is neither. */
    fun setDriveFolder(text: String): Boolean {
        val folderId = if (text.isBlank()) "" else GoogleDrive.folderIdOf(text) ?: return false
        driveLink = DriveLink(folderId)
        driveLinkRepository.save(driveLink)
        syncError = null
        if (folderId.isNotEmpty()) syncLedger(askForAccess = true)
        return true
    }

    /**
     * Brings the newest carteira.db from the Drive folder, if it differs from the copy on this phone. Any failure keeps
     * the copy. [askForAccess] opens Google's consent screen when needed; otherwise that only shows as an error.
     */
    fun syncLedger(askForAccess: Boolean = false) {
        val folderId = driveLink.folderId
        if (folderId.isEmpty() || syncingLedger) return
        syncingLedger = true
        if (askForAccess) syncError = null
        viewModelScope.launch {
            try {
                val authorization = withContext(Dispatchers.IO) { driveAuthorization.authorize() }
                if (authorization.hasResolution()) {
                    if (askForAccess) driveConsent = authorization.pendingIntent
                    else if (syncError == null) syncError = tr("Tap Sync now to give the app read access to Google Drive.")
                    return@launch
                }
                val updated = withContext(Dispatchers.IO) {
                    try {
                        downloadLedger(folderId, authorization.accessToken!!)
                    } catch (exception: DriveTokenRejected) {
                        // Play services may hand out a cached token that is no longer valid: ask for a new one once.
                        driveAuthorization.forget(authorization.accessToken!!)
                        downloadLedger(folderId, checkNotNull(driveAuthorization.authorize().accessToken) { tr("Access to Google Drive was not granted.") })
                    }
                }
                // The folder may have been changed meanwhile.
                if (driveLink.folderId != folderId) return@launch
                updated?.let {
                    ledger = it
                    factorComparison = null
                }
                driveLink = driveLink.copy(syncedAt = LocalDateTime.now().withNano(0).toString())
                driveLinkRepository.save(driveLink)
                syncError = null
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                // Only the kind of failure: messages may hold file ids.
                Log.w(TAG, "Could not sync carteira.db: ${exception.javaClass.simpleName}")
                syncError = when (exception) {
                    is IOException -> tr("No connection to Google Drive.")
                    is DriveTokenRejected -> tr("Access to Google Drive was not granted.")
                    else -> exception.message ?: exception.javaClass.simpleName
                }
            } finally {
                syncingLedger = false
            }
        }
    }

    /** The newer ledger, or null when the copy on this phone is already the newest. */
    private fun downloadLedger(folderId: String, token: String): Ledger? {
        val latest = checkNotNull(googleDrive.latestLedger(folderId, token)) { tr("There is no carteira.db in this Drive folder.") }
        if (ledgerRepository.has(latest)) return null
        return googleDrive.download(latest, token) { ledgerRepository.import(it, latest) }
    }

    fun driveConsentOpened() {
        driveConsent = null
    }

    fun driveConsentAnswered(answer: Intent?) {
        runCatching { driveAuthorization.checkConsent(answer) }
            .onSuccess { syncLedger() }
            .onFailure { syncError = it.message }
    }

    /** A failure keeps the orders shown before it. */
    private fun readLedger(read: LedgerRepository.() -> Ledger?) {
        importingLedger = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { ledgerRepository.read() }?.let {
                    ledger = it
                    factorComparison = null
                }
            } catch (exception: Exception) {
                Log.e(TAG, "Could not read carteira.db", exception)
                error = exception.message ?: tr("Import failed")
            } finally {
                importingLedger = false
            }
        }
    }

    /** Recomputes the last saved analysis from its stored prices, so results survive closing the app. */
    private fun restoreLastAnalysis() = viewModelScope.launch {
        val saved = withContext(Dispatchers.IO) { lastAnalysisRepository.load() } ?: return@launch
        // Earlier versions stored the settings, Pluggy secret included, in this file: rewrite it without the secret.
        if (saved.settings.pluggyClientSecret.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching { lastAnalysisRepository.save(saved.copy(settings = saved.settings.copy(pluggyClientSecret = ""))) }
            }
        }
        val restored = runCatching {
            withContext(Dispatchers.Default) { compute(saved.settings, saved.prices, saved.riskFreeRate, saved.riskFreeSource) }
        }.onFailure { Log.w(TAG, "Could not restore the last analysis", it) }.getOrNull() ?: return@launch
        // A new analysis started meanwhile wins.
        if (result == null) {
            result = restored
            analyzedSettings = saved.settings
            analyzedAt = saved.ranAt
        }
    }

    private fun compute(settings: PortfolioSettings, prices: PriceTable, riskFreeRate: Double, riskFreeSource: String) =
        Analysis.run(
            dates = prices.dates,
            prices = prices.prices,
            tickers = settings.tickers,
            marketProxy = settings.marketProxy.trim().uppercase().ifEmpty { null },
            riskFreeRate = riskFreeRate,
            riskFreeSource = riskFreeSource,
            allowShort = settings.allowShort,
            frequency = settings.frequency,
            current = settings.current,
            hypothetical = settings.hypothetical,
        )

    fun update(transform: (PortfolioSettings) -> PortfolioSettings) {
        settings = transform(settings)
        repository.save(settings)
    }

    /** Accepts one or many tickers separated by spaces, commas or new lines. */
    fun addTickers(text: String) = update { current ->
        val added = text.split(Regex("[\\s,;]+")).map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        current.copy(tickers = (current.tickers + added).distinct())
    }

    fun removeTicker(ticker: String) = update { it.copy(tickers = it.tickers - ticker) }

    /** Reads the settings again, e.g. after restoring a backup. */
    fun reloadSettings() {
        settings = repository.load()
    }

    fun dismissError() {
        error = null
    }

    fun dismissDownloadFailure() {
        downloadFailure = null
    }

    /** Runs [download]; if it fails, the error names [what] was being fetched. */
    private suspend fun <Value> obtaining(what: String, download: suspend () -> Value): Value = try {
        download()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        throw DownloadException("${LocalDateTime.now().withNano(0)}\n" + tr("Could not get %s.").format(what) + "\n\n" + exception.describe(), exception)
    }

    fun dismissMessage() {
        message = null
    }

    /** Replaces "My portfolio" with the share counts reported through Open Finance and adds any new tickers. */
    fun importHoldings() {
        val current = settings
        val itemIds = current.pluggyItemIds.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        val validation = when {
            current.pluggyClientId.isBlank() || current.pluggyClientSecret.isBlank() -> tr("Enter your Pluggy client ID and secret.")
            itemIds.isEmpty() -> tr("Enter at least one Pluggy item ID.")
            else -> null
        }
        if (validation != null) {
            error = validation
            return
        }

        importing = true
        error = null
        viewModelScope.launch {
            try {
                val holdings = Pluggy.fetchHoldings(current.pluggyClientId.trim(), current.pluggyClientSecret.trim(), itemIds)
                if (holdings.isEmpty()) {
                    error = tr("No stock, FII, BDR or ETF positions found in these connections.")
                } else {
                    val added = holdings.keys - current.tickers.toSet()
                    update {
                        it.copy(
                            tickers = (it.tickers + holdings.keys).distinct(),
                            current = PortfolioInput(InputMode.SHARES, holdings.mapValues { (_, quantity) -> quantity.toBigDecimal().stripTrailingZeros().toPlainString() }),
                        )
                    }
                    message = if (added.isEmpty()) tr("Imported %d positions.").format(holdings.size) else tr("Imported %d positions, added %s.").format(holdings.size, added.joinToString())
                }
            } catch (exception: Exception) {
                error = exception.message ?: tr("Import failed")
            } finally {
                importing = false
            }
        }
    }

    fun analyze() {
        val current = settings
        val tickers = current.tickers
        val riskFreeProxy = current.riskFreeProxy.trim().uppercase().ifEmpty { null }
        val typedRiskFreeRate = parseNumber(current.riskFreePercent)?.div(100)
        val lookbackDays = parseNumber(current.lookbackAmount)?.times(current.lookbackUnit.days)?.roundToLong()
        val startDate = parseDate(current.startDate)
        // Price window [start, end): the end is exclusive.
        val end = when (current.periodMode) {
            // Ends on the last trading day of the previous month, as in the CLI.
            PeriodMode.LOOKBACK -> LocalDate.now().withDayOfMonth(1)
            PeriodMode.DATES -> if (current.endLatest) LocalDate.now().plusDays(1) else parseDate(current.endDate)?.plusDays(1)
        }
        val start = when (current.periodMode) {
            PeriodMode.LOOKBACK -> lookbackDays?.takeIf { it > 0 }?.let { end?.minusDays(it) }
            PeriodMode.DATES -> startDate
        }
        val validation = when {
            tickers.size < 2 -> tr("Add at least two tickers.")
            riskFreeProxy == null && typedRiskFreeRate == null -> tr("Enter a valid risk-free rate.")
            current.periodMode == PeriodMode.LOOKBACK && start == null -> tr("Enter a positive lookback.")
            current.periodMode == PeriodMode.DATES && startDate == null -> tr("Pick a start date.")
            end == null -> tr("Pick an end date or use the latest available.")
            start == null || start >= end -> tr("The start date must be before the end date.")
            else -> null
        }
        if (validation != null) {
            error = validation
            return
        }

        val marketProxy = current.marketProxy.trim().uppercase().ifEmpty { null }
        val fetchTickers = (tickers + listOfNotNull(marketProxy)).distinct()
        val key = listOf(fetchTickers, start, end, current.frequency).toString()

        loading = true
        error = null
        viewModelScope.launch {
            try {
                // CDI or SELIC come from the Banco Central; anything else is a Yahoo yield ticker.
                val centralBankRate = riskFreeProxy?.let { BancoCentral.rateNamed(it) }
                val riskFreeRate = when {
                    centralBankRate != null -> obtaining(tr("the risk-free rate %s from Banco Central").format(centralBankRate.label)) {
                        BancoCentral.fetchRate(centralBankRate, end!!)
                    }
                    riskFreeProxy != null -> obtaining(tr("the risk-free rate %s from Yahoo Finance").format(riskFreeProxy)) {
                        YahooFinance.fetchRiskFreeRate(riskFreeProxy, end!!)
                    }
                    else -> typedRiskFreeRate!!
                }
                val prices = cachedPrices.takeIf { cachedKey == key }
                    ?: obtaining(tr("the adjusted closing prices from Yahoo Finance (%s to %s)").format(start, end!!.minusDays(1))) {
                        YahooFinance.fetchPrices(fetchTickers, start!!, end, current.frequency)
                    }
                cachedPrices = prices
                cachedKey = key
                Log.i(
                    TAG,
                    "Analyzing ${tickers.size} tickers, ${current.frequency} from $start to $end (exclusive): " +
                        "${prices.dates.size} price rows ${prices.dates.firstOrNull()} → ${prices.dates.lastOrNull()}, rf=$riskFreeRate",
                )
                val riskFreeSource = when {
                    centralBankRate != null -> "${centralBankRate.label}, Banco Central"
                    riskFreeProxy != null -> tr("fetched from %s").format(riskFreeProxy)
                    else -> tr("entered")
                }
                result = withContext(Dispatchers.Default) { compute(current, prices, riskFreeRate, riskFreeSource) }
                analyzedSettings = current
                analyzedAt = LocalDateTime.now().withNano(0)
                // The Pluggy secret stays in the encrypted store only.
                val saved = LastAnalysisRepository.LastAnalysis(current.copy(pluggyClientSecret = ""), prices, riskFreeRate, riskFreeSource, analyzedAt!!)
                // Losing the saved copy only means re-running after a restart, so a failed write is not an error.
                withContext(Dispatchers.IO) { runCatching { lastAnalysisRepository.save(saved) } }
                capmTab = 1
            } catch (exception: Exception) {
                Log.e(TAG, "Analysis failed: tickers=$tickers, frequency=${current.frequency}, period=$start → $end (exclusive)", exception)
                if (exception is DownloadException) downloadFailure = exception.message
                else error = exception.message ?: tr("Analysis failed")
            } finally {
                loading = false
            }
        }
    }

    /** Scores the stocks you hold on the book's factors and splits this month's money into whole shares to buy. */
    fun calculateFactors() {
        val current = settings
        val investment = factorInvestment()
        val holdings = factorHoldings(current)
        val validation = when {
            current.current.mode != InputMode.SHARES -> tr("Enter My portfolio as share counts in Portfolio → Holdings.")
            holdings.isEmpty() -> tr("Enter the shares you hold in Portfolio → Holdings, or import them.")
            else -> null
        }
        if (validation != null) {
            error = validation
            return
        }

        calculatingFactors = true
        error = null
        viewModelScope.launch {
            try {
                val fundamentusStart = System.currentTimeMillis()
                val market = obtaining(
                    tr("the ratios E/P, B/P, EBIT/EV, GP/A, ROE, ROIC, net debt / equity and market cap of %s from %s")
                        .format(holdings.keys.joinToString(), Fundamentus.URL_RESULTS),
                ) { Fundamentus.fetch() }
                val fundamentusMillis = System.currentTimeMillis() - fundamentusStart
                Log.i(TAG, "Factors: Fundamentus returned ${market.size} rows in $fundamentusMillis ms")

                // Month-end closes of the 13 completed months momentum needs; the last row is the latest close.
                val start = LocalDate.now().withDayOfMonth(1).minusMonths(13)
                val end = LocalDate.now().plusDays(1)
                val yahooStart = System.currentTimeMillis()
                // One request per ticker so a ticker Yahoo doesn't know only loses its momentum score.
                val fetched = coroutineScope {
                    (holdings.keys + IBOVESPA).map { ticker ->
                        async { ticker to runCatching { YahooFinance.fetchPrices(listOf(ticker), start, end, Frequency.MONTHLY) } }
                    }.awaitAll()
                }
                val yahooMillis = System.currentTimeMillis() - yahooStart
                val closes = fetched.mapNotNull { (ticker, outcome) ->
                    outcome.getOrNull()?.let { table -> ticker to table.dates.zip(table.prices.map { row -> row[0] }) }
                }.toMap()
                val priceErrors = fetched.mapNotNull { (ticker, outcome) ->
                    outcome.exceptionOrNull()?.let { exception ->
                        Log.w(TAG, "Factors: no prices for $ticker", exception)
                        ticker to exception.describe().removePrefix("$ticker: ")
                    }
                }.toMap()
                val momentum = closes.mapNotNull { (ticker, series) ->
                    FactorModel.momentum12to1(series, LocalDate.now())?.let { ticker to it }
                }.toMap()
                Log.i(TAG, "Factors: Yahoo closes for ${closes.size} tickers in $yahooMillis ms, momentum $momentum, failed ${priceErrors.keys}")

                val plan = withContext(Dispatchers.Default) {
                    FactorModel.plan(
                        holdings = holdings,
                        market = market,
                        momentum = momentum - IBOVESPA,
                        indexMomentum = momentum[IBOVESPA],
                        latestPrices = closes.mapValues { (_, series) -> series.last().second },
                        investment = investment,
                    )
                }
                plan.stocks.forEach { stock ->
                    Log.i(
                        TAG,
                        "Factors: ${stock.ticker} ${stock.status} scores=${stock.scores} price=${stock.price} " +
                            "weight ${stock.currentWeight} -> target ${stock.targetWeight}, buy ${stock.sharesToBuy}",
                    )
                }
                Log.i(TAG, "Factors: spent ${plan.spent} of ${plan.investment} against ${plan.marketSize} liquid stocks")
                filingsJob?.cancel()
                factorPlannedAt = LocalDateTime.now().withNano(0)
                factorPlan = plan
                factorDebug = FactorDebug(factorPlannedAt!!, market.size, fundamentusMillis, yahooMillis, closes, priceErrors)
                factorInputs = holdings to investment
                filingsJob = checkFilings(plan)
            } catch (exception: Exception) {
                Log.e(TAG, "Factor calculation failed: holdings=${holdings.keys}, investment=$investment", exception)
                if (exception is DownloadException) downloadFailure = exception.message
                else error = exception.message ?: tr("Calculation failed")
            } finally {
                calculatingFactors = false
            }
        }
    }

    /** Runs after the orders are shown, which it never changes: it only adds warnings, or why there was nothing to compare. */
    private fun checkFilings(plan: FactorPlan) = viewModelScope.launch {
        val start = System.currentTimeMillis()
        val stocks = plan.stocks.mapNotNull { stock -> stock.fundamentals?.let { stock.ticker to it } }.toMap()
        val results = cvm.check(stocks, LocalDate.now())
        Log.i(TAG, "Factors: CVM filings compared in ${System.currentTimeMillis() - start} ms: $results")
        factorDebug = factorDebug?.copy(filings = results)
    }

    /** Share counts above zero from My portfolio. */
    private fun factorHoldings(settings: PortfolioSettings) =
        settings.current.values.mapValues { (_, text) -> parseNumber(text) ?: 0.0 }.filterValues { it > 0 }

    /** This month's amount; with none typed, the scores are still calculated, with nothing to buy. */
    private fun factorInvestment() = parseNumber(monthlyInvestment)?.coerceAtLeast(0.0) ?: 0.0

    /** Whether the shown factor result came from an earlier day or from different holdings or amount. */
    val factorPlanOutdated: Boolean
        get() {
            val plannedAt = factorPlannedAt ?: return false
            return plannedAt.toLocalDate() != LocalDate.now() ||
                factorInputs != (factorHoldings(settings) to factorInvestment())
        }

    /**
     * Calculates when there is no result yet or it is from an earlier day, so the tab always shows
     * up-to-date scores, weights and explanations without tapping Calculate orders.
     */
    fun refreshFactorsIfNeeded() {
        if (calculatingFactors || heldShares.isEmpty()) return
        val plannedAt = factorPlannedAt
        if (plannedAt == null || plannedAt.toLocalDate() != LocalDate.now()) calculateFactors()
    }

    /** The stocks in My portfolio; empty when it is entered as weights, since orders need share counts to compare with. */
    val heldTickers: List<String> get() = heldShares.keys.toList()

    /** Share counts by ticker; empty when My portfolio is entered as weights. */
    val heldShares: Map<String, Double> get() = if (settings.current.mode == InputMode.SHARES) factorHoldings(settings) else emptyMap()

    /** Fetches prices when some holding has none yet or they are from an earlier day. */
    fun refreshHoldingsIfNeeded() {
        val unpriced = heldShares.keys - holdingPrices.keys - holdingPriceErrors.keys
        if (unpriced.isNotEmpty() || holdingsTriedOn != LocalDate.now()) refreshHoldings()
    }

    /** Downloads the latest price of every stock held. If all fail (e.g. offline), the earlier prices stay. */
    fun refreshHoldings() {
        val tickers = heldTickers
        if (refreshingHoldings || tickers.isEmpty()) return
        refreshingHoldings = true
        viewModelScope.launch {
            try {
                val today = LocalDate.now()
                val fetched = coroutineScope {
                    tickers.map { ticker ->
                        // Two weeks back, so holidays still leave a close.
                        async { ticker to runCatching { YahooFinance.fetchHistory(ticker, today.minusDays(14), today.plusDays(1)).last().second.traded } }
                    }.awaitAll()
                }
                val prices = fetched.mapNotNull { (ticker, outcome) -> outcome.getOrNull()?.let { ticker to it } }.toMap()
                holdingPriceErrors = fetched.mapNotNull { (ticker, outcome) ->
                    outcome.exceptionOrNull()?.let { exception ->
                        Log.w(TAG, "Overview: no price for $ticker", exception)
                        ticker to exception.describe().removePrefix("$ticker: ").substringBefore(" · http")
                    }
                }.toMap()
                holdingsTriedOn = today
                if (prices.isNotEmpty()) {
                    holdingPrices = prices
                    holdingsPricedAt = LocalDateTime.now()
                }
            } finally {
                refreshingHoldings = false
            }
        }
    }

    /** The stocks in My portfolio, entered as share counts or as weights. */
    val proventoTickers: Set<String> get() = factorHoldings(settings).keys

    /** Checks the proventos when the last check is hours old or a stock was added since. */
    fun checkProventosIfDue() {
        if (proventoLog.isDue(proventoTickers, LocalDateTime.now())) checkProventos()
    }

    /** Asks B3 for the proventos of the stocks held and warns about the ones that are new or changed since the last check. */
    fun checkProventos() {
        val tickers = proventoTickers
        val issuers = tickers.mapNotNull { B3Ticker.parse(it)?.issuer }
        if (checkingProventos || issuers.isEmpty()) return
        checkingProventos = true
        viewModelScope.launch {
            try {
                val check = b3Proventos.fetch(issuers)
                check.forEach { (issuer, outcome) -> outcome.onFailure { Log.w(TAG, "Proventos: could not check $issuer", it) } }
                keepProventos(proventoLog.after(check, tickers, LocalDateTime.now().withNano(0)))
            } finally {
                checkingProventos = false
            }
        }
    }

    fun markProventosSeen() = keepProventos(proventoLog.copy(warnings = emptyList()))

    private fun keepProventos(log: ProventoLog) {
        proventoLog = log
        // Losing the file only means the next check has nothing to compare with.
        runCatching { proventoLogRepository.save(log) }.onFailure { Log.w(TAG, "Could not save the proventos", it) }
    }

    /** Downloads the latest price of every stock in carteira.db. A stock whose price fails keeps its earlier one. */
    suspend fun refreshLedgerPrices() {
        val today = LocalDate.now()
        val fetched = coroutineScope {
            ledger?.positions.orEmpty().map { position ->
                // Two weeks back, so holidays still leave a close.
                async { position.ticker to runCatching { YahooFinance.fetchHistory("${position.ticker}.SA", today.minusDays(14), today.plusDays(1)).last() } }
            }.awaitAll()
        }
        ledgerPrices = ledgerPrices + fetched.mapNotNull { (ticker, outcome) ->
            outcome.onFailure { Log.w(TAG, "Average price: no price for $ticker", it) }
                .getOrNull()?.let { (date, close) -> ticker to (date to close.traded) }
        }
    }

    /** The day the track record starts: the one picked, else the first one recorded by hand before, else the first purchase. */
    val trackRecordSince: LocalDate?
        get() = parseDate(settings.trackRecordSince)
            ?: settings.factorRecords.firstOrNull()?.let { parseDate(it.date) }
            ?: ledger?.movements?.filter { it.type == MovementType.BUY }?.minOfOrNull { it.date }

    fun setTrackRecordSince(date: String) {
        update { it.copy(trackRecordSince = date) }
        factorComparison = null
    }

    /** Values the purchases in carteira.db today against the Ibovespa, an equal split and a split by holdings. */
    fun comparePurchases() {
        val days = FactorBacktest.purchaseDays(ledger?.movements ?: return, trackRecordSince ?: return)
        if (days.isEmpty()) {
            error = tr("There are no purchases from this date on.")
            return
        }
        comparingFactors = true
        error = null
        viewModelScope.launch {
            try {
                val tickers = days.flatMap { it.spent.keys + it.heldBefore.keys }.toSet() + FactorBacktest.INDEX
                // A week before the first purchase, so its date has a close at or before it.
                val start = days.first().date.minusDays(7)
                val end = LocalDate.now().plusDays(1)
                val fetched = coroutineScope {
                    tickers.map { ticker ->
                        async {
                            ticker to runCatching { YahooFinance.fetchHistory(ticker, start, end) }
                                .onFailure { Log.w(TAG, "Factors: no prices for $ticker to compare", it) }
                        }
                    }.awaitAll()
                }
                val series = fetched.mapNotNull { (ticker, outcome) ->
                    outcome.getOrNull()?.let { ticker to it }
                }.toMap()
                val errors = fetched.mapNotNull { (ticker, outcome) ->
                    outcome.exceptionOrNull()?.let { ticker to it.describe().removePrefix("$ticker: ") }
                }.toMap()
                val comparison = FactorBacktest.compare(
                    days,
                    closeThatDay = { ticker, date -> series[ticker]?.let { FactorBacktest.closeOn(it, date)?.traded } },
                    growth = { ticker, date ->
                        series[ticker]?.let { closes -> FactorBacktest.closeOn(closes, date)?.let { closes.last().second.adjusted / it.adjusted } }
                    },
                ).copy(errors = errors)
                factorComparison = comparison
            } catch (exception: Exception) {
                Log.e(TAG, "Factor comparison failed", exception)
                error = exception.message ?: tr("Calculation failed")
            } finally {
                comparingFactors = false
            }
        }
    }
}
