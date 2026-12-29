# Buddy

Android app to plan how much to invest each month and where to put it. The bottom bar has four sections:

- **Budget**: loads your recurring expenses, lets you adjust amounts, and instantly shows how much you have free to spend.
- **Portfolio**: what you hold and what it is worth.
- **Factors**: turns each month's investment into buy orders for the stocks you hold, following factor-based investing.
- **CAPM**: mean-variance analysis (port of the `capm` CLI). Finds the tangency portfolio for your tickers and shows where your own portfolio sits.

## Budget features

Port of the `budget.py` CLI. Three tabs: Plan, Report and History.

- Pre-populated expenses from config (same format as `budget.py`)
- Real-time balance calculation as you edit amounts: net salary + leftover + inflows − outflows, shown as "FREE TO SPEND" (green) or "DEFICIT" (red)
- Expenses grouped by category (Housing, Food, Health, etc.) with collapsible sections, plus Debts and Taxes
- Tap an item to set its day, whether it goes on the credit card (fatura) and whether it is an inflow
- Proventos (income received before the fatura debits), and the fatura as one total instead of itemized
- One-off extra expenses and bonuses for the month
- Report: payment timeline by day, fatura and non-fatura breakdowns, debts, taxes, outflows by category and changes vs last month; share it as a CLI-style `output.txt` or a styled PDF with a category pie and the history
- History: save the month (saving again replaces it), then see each month's categories with % of expenses, fatura/non-fatura split and averages over all or the last 3/6/12 months. Same file format as `budget_history.json`
- Remembered values: a new month starts with last month's balance as leftover and last month's fatura total
- Save as defaults: pick which of this month's changed values (salary, proventos, any item's amount/day/fatura/inflow) become the new defaults
- This month's edits are kept until the month changes
- Add, rename, recategorize and delete recurring expenses, debts and taxes in the app, without editing the config file

## Portfolio and CAPM features

- Overview tab: the total value of "My portfolio", a ring chart, and each stock's percentage and value at Yahoo Finance's latest price (assumed to be in R$), with a button to refresh the prices. Tap a slice or a stock to highlight its slice and see its name, percentage and value in the middle of the ring
- Proventos: when the app opens, at most every 6 hours, or when you tap Check now, the stocks you hold are looked up on B3 and the dividends, JCP and other cash payments that are new or changed since the last check (e.g. a payment date was set) raise a warning at the top of the Overview tab and a badge on Portfolio, until you mark them as seen. Each shows the gross amount per share, the approval, the last day with the right (data com), the ex-date and the payment date, for your share class only. A stock's first check is only remembered. There are no notifications while the app is closed. **B3 lists a provento only after its data com**, so a warning says what you will be paid, not what to buy in time. The [service](https://sistemaswebb3-listados.b3.com.br/) is unofficial: if it fails or its answer changes, the card says so. Checked in December 2026 against Bloomberg for 17 tickers (78 ex-dates): ex-dates and gross amounts match (Bloomberg shows JCP after tax)
- Average price tab: import `carteira.db`, a SQLite database generated outside the app, to see each stock's average price, quantity and cost, and when the data was updated, next to the stock's latest price on Yahoo Finance, its date and how far above or below the average it is, fetched each time the tab opens. Tap a stock for a chart of every price paid until today against the average price, with splits and bonus shares marked (press a dot or slide across the chart to see a purchase's price and quantity), and the list of its orders. The prices are the ones paid, not adjusted for splits
- Sync with Google Drive: paste the link of the folder that holds `carteira.db` and the app brings the newest one every time it opens, or when you tap Sync now. A download replaces the copy on the phone only if its size and SHA-256 match Drive's, it passes SQLite's integrity check and its schema is version 2 or later; otherwise, and offline, the earlier copy stays and the screen says why. The folder's id stays on the phone, outside every backup, and no token is stored. It needs a one-time [setup](#google-drive-sync-setup). Importing a file by hand also works
- The app only reads that database and calculates none of its numbers. It keeps a private copy outside Android's cloud backup and Buddy's own backups; importing again replaces it. Never commit a real one: the tests build theirs with invented numbers
- Editable ticker list (B3 tickers need `.SA`) and market benchmark (default `^BVSP`)
- Risk-free rate, daily, weekly or monthly returns, short selling on/off
- Period as a lookback (days/weeks/months/years, ending on the last trading day of the previous month) or as start and end dates, with the end optionally set to the latest available close
- Prices from Yahoo Finance (daily adjusted closes; weekly and monthly use the last close of each week or month)
- Tangency portfolio: weights, expected return, volatility, Sharpe ratio, market beta and Bloomberg-adjusted beta
- Mean-variance diagram: efficient frontier, CML, assets, tangency point, your portfolio and a hypothetical one
- Your portfolio and a hypothetical one, entered as share counts or weights (or pasted in the CLI's `TICKER VALUE` file format; Copy list copies every position in the same format)
- CML allocation for risk aversion A (1, 2, 5 and your own) and capital split into whole shares
- Per-asset betas (vs tangency and vs market) and a correlation heatmap
- Risk-free rate typed in, CDI or Selic from the Banco Central's public API, or a Yahoo yield ticker (e.g. `^IRX`, `^TNX`)
- Tangency verification: (μᵢ − rf) / Cov(rᵢ, r_T) must match across assets (when shorts are allowed)
- Intermediate values (prices, returns, means, covariance), like the CLI's `--verbose`
- Copy the full text report or share it as `output.txt`; share either chart as a PNG
- Share a styled A4 PDF report: the inputs used (risk-free rate and source, lookback, price window, frequency, etc.), summary, both charts and all tables
- Import "My portfolio" from Open Finance via [Pluggy](https://docs.pluggy.ai) (free for personal use through MeuPluggy): stocks, FIIs, BDRs and ETFs become share counts, missing tickers are added. Client ID, secret and item IDs are entered in the app and stay on the phone; the secret is encrypted with a key held in the Android Keystore
- Every setting is saved on the device
- The last analysis is saved too: reopening the app shows its results again without downloading anything
- A "What these numbers mean" glossary of every parameter and metric, at the end of the results and the PDF

The math lives in `app/src/main/java/com/buddy/budget/portfolio/model/PortfolioMath.kt` and is unit-tested against the Python CLI:

```bash
./gradlew testDebugUnitTest
```

## Factors features

Factors applies the factor investing approach of *Your Complete Guide to Factor-Based Investing: The Way Smart Money Invests Today* (Andrew L. Berkin and Larry E. Swedroe, BAM ALLIANCE Press, 2016) to the B3 stocks you already hold:

- Type how much you want to invest this month and tap Calculate orders: it lists how many whole shares of each stock to buy, what is spent and what is left over. It never sells and never suggests stocks you don't hold
- Holdings are the share counts in "My portfolio" in Portfolio → Holdings (typed or imported from Open Finance)
- Each stock is scored from 0 to 1 against every liquid B3 stock (at least R$ 1 million traded a day, one share class per company, the most traded) on the factors the book keeps for stocks, each measured more than one way:
  - value: earnings yield, book-to-price and EBIT/EV
  - profitability/quality: gross profit / assets, ROE, ROIC and low net debt / equity. A 0 for ROIC or net debt on Fundamentus means it has no figure (as for banks and insurers), so it is left out of the score and listed as missing
  - size: smaller market cap scores higher
  - momentum: 0.5 plus the stock's return minus the Ibovespa's, limited to 0–1, over the 11 months before the last completed month (e.g. throughout December 2026: end of November 2025 to end of October 2026)
- Target weights are proportional to the average score. Stocks losing money, with negative equity, or not listed by Fundamentus (ETFs, FIIs) get no new money
- The money buys one share at a time of the stock furthest below its target, so the portfolio is rebalanced without selling
- Ratios come from one request to [Fundamentus](https://www.fundamentus.com.br/resultado.php); momentum uses Yahoo Finance monthly closes. Fundamentus is an unofficial page: if it changes, the tab shows which column is missing
- Prices and ratios are always downloaded fresh (no caches). Order prices are Yahoo Finance's latest price, falling back to Fundamentus' previous close. A result from an earlier day is recalculated when the tab opens, and a result whose holdings or amount changed is flagged
- Metrics that could not be obtained are listed above the orders: the ticker, the metric, the source, the reason (the HTTP error, or what the Fundamentus page shows in that column) and what the calculation did without it. If nothing can be calculated, a dialog says what was being fetched, for which tickers and why it failed. Both can be copied
- Check against CVM filings: once the orders are shown, equity and the last 12 months' revenue and profit of each stock you hold are compared with what the company filed ([CVM open data](https://dados.cvm.gov.br/dados/CIA_ABERTA/DOC/), about 6 MB, or 14 MB when the parent companies' statements are needed too; kept on the phone until CVM publishes a new version). A figure more than 10% away raises a warning; the scores and orders are not changed. Stocks whose ticker isn't in CVM's register (in December 2026 CSNA3, BPAC11, CMIN3, MBRF3 and AURA33) are listed as not compared, and so is a figure Fundamentus lacks, such as some banks' revenue. If CVM can't be reached, the card says so
- The tab explains each score: strongest and weakest metric, momentum against the Ibovespa, distance from target and cautions. Tap a stock to see its ratios next to the market median and their scores, or copy the explanations of one stock (its copy icon) or of all of them to paste elsewhere, e.g. into a chat with an AI (no share counts or amounts)
- "Each factor explained, with examples" covers the idea, every metric worked through on an invented company, the dates its data covers, the score and its weak points
- Copy for research and Share give a text report to research the stocks elsewhere, e.g. with an AI: what to check, missing metrics, scores, weights, why each stock scored as it did (each ratio with the market median and its score, momentum against the Ibovespa, distance from target, cautions), definitions and links. It shows weights and never share counts or amounts. Share PDF report has the orders with shares and amounts, the same explanations and allocation pies before and after. The Debug card shows download timings and failed tickers, and copies every number the calculation used (month-end closes, target values and gaps, raw Fundamentus rows); the steps are also logged under the `Portfolio` tag in logcat
- Track record: values your purchases in the imported `carteira.db`, from a date you pick, at today's prices with dividends (Yahoo adjusted closes), against the same money on the same days in the Ibovespa, at that day's close, split equally among the stocks you held, or split in proportion to them. Nothing is typed: the orders are only in that database. Shares sold later count as if you still had them. If Yahoo has no prices for a ticker, a warning names it and its money is valued at what was paid. Fundamentus has no history, so past months can't be replayed with the factor scores
- Fundamentus was checked against CVM filings (ITR of 30/09/2026) for ten large stocks: equity, gross margin and ROE match. Its share counts include treasury shares and can lag cancellations, so market cap and P/VP can be a few percent high (e.g. VALE3); bank equity is the parent company's

## To do

- [ ] Warn about proventos before their data com, while there is still time to buy. B3's service lists them only afterwards, and so does Fundamentus, so this needs another source. First thing to look into: the notices to shareholders that companies file with CVM

## Backup

The ⋮ menu on every section backs up all app data (budget defaults, history, this month's plan and portfolio settings) to a JSON file you can save anywhere, and restores it. Backups never include the Pluggy client secret.

## Prerequisites

- JDK 17 or 21 (check with `java -version`). Gradle 8.9 does not run on JDK 25; with mise: `mise install java@temurin-21` and `export JAVA_HOME=$(mise where java@temurin-21)`
- Android SDK with platform 35 and build-tools 35.0.0

### Installing Android SDK (if needed)

```bash
# Download command-line tools
mkdir -p ~/Android/Sdk/cmdline-tools
cd /tmp
curl -sL "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" -o cmdtools.zip
unzip -qo cmdtools.zip
mv cmdline-tools ~/Android/Sdk/cmdline-tools/latest

# Set environment variable (add to your .bashrc or .zshrc)
export ANDROID_HOME="$HOME/Android/Sdk"

# Accept licenses and install required components
yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager "platforms;android-35" "build-tools;35.0.0"
```

## Build

```bash
./build.sh            # runs the unit tests and builds the APK
./build.sh --install  # also installs it on the phone connected over USB
```

The script picks a JDK 17/21 (`JAVA_HOME`, or mise's Temurin 21) and defaults `ANDROID_HOME` to `~/Android/Sdk`. The APK will be at: `app/build/outputs/apk/debug/app-debug.apk`

## Install

```bash
# Connect your Android device via USB (with USB debugging enabled) or start an emulator
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Google Drive sync setup

The app asks Google for read-only access to Drive (`drive.readonly`) and is recognized by its package name and signature, so no client ID or secret goes in the code. For your own use:

1. Open Google Cloud's [Personal mode page](https://console.cloud.google.com/auth/overview/personal) with the Google account that owns the folder: only the account that creates the project can authorize the app. Personal mode needs no verification and its access does not expire after 7 days
2. Choose Android as the application type, with package name `com.buddy.budget` and the SHA-1 of the key that signs your build. For debug builds: `keytool -list -v -keystore ~/.android/debug.keystore -storepass android`
3. Enable the [Google Drive API](https://console.cloud.google.com/apis/library/drive.googleapis.com) in that project
4. In the app, Portfolio → Average price → Sync with Google Drive, paste the folder's link and accept Google's request

A build signed with another key, e.g. from another computer, needs its SHA-1 added as another Android client.

## Customizing expenses

Edit `app/src/main/assets/budget_config.json` to change the default expenses, salary, debts, and taxes. That file holds sample values; to keep your real numbers out of git, put them in `app/src/debug/assets/budget_config.json` (gitignored), which debug builds use instead. The format matches the Python `budget_config.json`:

```json
{
  "fatura_debit_day": 10,
  "income": 5000,
  "expenses": [
    { "name": "Rent", "amount": 1200, "day": 5, "category": "housing", "is_fatura": false }
  ],
  "taxes": [
    { "name": "Income Tax", "amount": 300, "day": null, "is_fatura": false }
  ],
  "debts": [
    { "name": "Loan", "amount": 500, "day": 1, "is_fatura": false }
  ]
}
```

Rebuild after editing the config.
