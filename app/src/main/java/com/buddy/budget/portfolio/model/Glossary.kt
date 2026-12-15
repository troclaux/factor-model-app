package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.i18n.Language

/** Plain-language explanations of every parameter and metric, shown at the end of the results and the PDF. */
object Glossary {

    data class Entry(val term: String, val explanation: String)

    val parameters: List<Entry> get() = if (AppLanguage.current == Language.PT) portugueseParameters else englishParameters
    val metrics: List<Entry> get() = if (AppLanguage.current == Language.PT) portugueseMetrics else englishMetrics
    val factors: List<Entry> get() = if (AppLanguage.current == Language.PT) portugueseFactors else englishFactors

    private val englishFactors = listOf(
        Entry(
            "Liquid B3 market",
            "Every stock on Fundamentus trading at least R$ 1 million a day over the last two months, one share class per " +
                "company (the most traded), so PETR3 and PETR4 count once. Each of your stocks is " +
                "compared against these, so a score of 0.8 means it beats 80% of them on that factor.",
        ),
        Entry(
            "Value (V)",
            "How cheap the stock is: the average of its percentiles on earnings yield (E/P), book-to-price (B/P) and EBIT/EV. " +
                "Using several measures follows the book's robustness test.",
        ),
        Entry(
            "Profitability/quality (P)",
            "The average of its percentiles on gross profit / assets, ROE, ROIC and low net debt / equity. Gross profit / " +
                "assets is gross margin × (price / assets) ÷ (price / sales); measures Fundamentus shows as 0 are left out, so banks use ROE only.",
        ),
        Entry("Size (S)", "Smaller market capitalization (price / book × equity) scores higher."),
        Entry(
            "Momentum (M)",
            "0.5 plus the stock's return minus the Ibovespa's, both over the 11 months before the last completed month: level " +
                "with the index scores 0.5, 20 points ahead 0.7, and 50 or more ahead (behind) 1 (0). The last completed month and the current one are skipped because recent moves tend to reverse.",
        ),
        Entry("Score", "The average of V, P, S and M (of those available)."),
        Entry(
            "Target weight",
            "Each stock's score squared, divided by the sum of the squared scores, so higher scores get clearly more. Stocks losing money, with negative equity or without " +
                "data get 0%: they are kept but get no new money.",
        ),
        Entry(
            "Orders",
            "One whole share at a time goes to the stock furthest below its target value (target × (portfolio + this " +
                "month's money)) until no share of a stock below target fits in what is left.",
        ),
    )

    private val portugueseFactors = listOf(
        Entry(
            "Mercado líquido da B3",
            "Todas as ações do Fundamentus com pelo menos R$ 1 milhão negociado por dia nos últimos dois meses, uma classe por " +
                "empresa (a mais negociada), então PETR3 e PETR4 contam uma vez. Cada ação sua é " +
                "comparada com elas, então uma nota 0,8 quer dizer que ela supera 80% delas nesse fator.",
        ),
        Entry(
            "Valor (V)",
            "O quanto a ação está barata: a média dos seus percentis em lucro/preço (L/P), patrimônio/preço (VP/P) e EBIT/EV. " +
                "Usar várias medidas segue o teste de robustez do livro.",
        ),
        Entry(
            "Rentabilidade/qualidade (P)",
            "A média dos seus percentis em lucro bruto / ativos, ROE, ROIC e baixa dívida líquida / patrimônio. Lucro bruto / " +
                "ativos é margem bruta × (preço / ativos) ÷ (preço / receita); medidas que o Fundamentus mostra como 0 ficam de fora, então bancos usam só o ROE.",
        ),
        Entry("Tamanho (S)", "Valor de mercado menor (P/VP × patrimônio) tem nota maior."),
        Entry(
            "Momento (M)",
            "0,5 mais o retorno da ação menos o do Ibovespa, ambos nos 11 meses antes do último mês completo: empatar com o " +
                "índice dá 0,5, 20 pontos acima dá 0,7, e 50 ou mais acima (abaixo) dá 1 (0). O último mês completo e o atual ficam de fora porque movimentos recentes costumam se reverter.",
        ),
        Entry("Nota", "A média de V, P, S e M (dos disponíveis)."),
        Entry(
            "Peso alvo",
            "O quadrado da nota de cada ação dividido pela soma dos quadrados das notas, para as notas maiores receberem bem mais. Ações com prejuízo, patrimônio negativo ou sem dados ficam " +
                "com 0%: são mantidas, mas não recebem dinheiro novo.",
        ),
        Entry(
            "Ordens",
            "Uma ação inteira por vez vai para a ação mais abaixo do seu valor alvo (alvo × (carteira + o dinheiro do mês)) " +
                "até não caber mais nenhuma ação de um papel abaixo do alvo no que sobrou.",
        ),
    )

    private val englishParameters = listOf(
        Entry(
            "Tickers",
            "The assets analysed. B3 tickers need the .SA suffix (PETR4.SA). Prices are Yahoo Finance closes adjusted " +
                "for dividends and splits, so returns include what you would have received.",
        ),
        Entry(
            "Market benchmark",
            "The index that stands in for \"the market\" when computing market betas, e.g. ^BVSP (Ibovespa) or SPY. " +
                "Leave it blank to skip market betas.",
        ),
        Entry(
            "Risk-free rate",
            "The annual return of an asset with no risk, such as Selic/CDI or a short-term Treasury bill. Every \"excess " +
                "return\" below is measured over it, and it is where the Capital Market Line starts. With CDI or Selic as " +
                "the proxy the app uses the Banco Central's latest annualized rate before the end of the window; with a " +
                "Yahoo yield ticker (e.g. ^IRX) that yield's latest close. Pick a maturity that matches your investment horizon.",
        ),
        Entry(
            "Period",
            "The price history used for every estimate. Lookback counts back from the last trading day of the previous " +
                "month; Dates uses your start and end (or the latest close). A longer period gives more data but mixes in " +
                "older market conditions that may no longer hold.",
        ),
        Entry(
            "Return frequency",
            "How often prices are sampled: daily (252 periods a year), weekly (52) or monthly (12). Weekly and monthly use " +
                "the last close of each week or month. Higher frequency gives more observations from the same period; " +
                "daily data is noisier and can understate correlation between thinly traded stocks.",
        ),
        Entry(
            "Short selling",
            "When allowed, weights can be negative: selling borrowed shares to fund larger positions elsewhere. When " +
                "forbidden, every weight is at least 0%, which is how most individual investors actually invest.",
        ),
        Entry(
            "Risk aversion (A)",
            "How much you dislike risk. The optimal share of your money in the tangency portfolio is " +
                "(E[r_T] − rf) / (A × σ_T²); the rest goes to the risk-free asset. A ≥ 5 is conservative, around 2 " +
                "moderate, 1 or less aggressive.",
        ),
        Entry(
            "Capital",
            "The amount you want to invest. It is split between the risk-free asset and the tangency portfolio (using " +
                "A if set, otherwise 100% in the tangency portfolio) and turned into whole shares at the last close.",
        ),
        Entry(
            "My portfolio and Hypothetical portfolio",
            "Portfolios to compare with the tangency portfolio. Share counts are turned into weights by market value " +
                "(shares × last price ÷ total), not by number of shares.",
        ),
    )

    private val englishMetrics = listOf(
        Entry(
            "Observations",
            "The number of returns in the window. Each return is the change from one price to the next: " +
                "P(t) / P(t−1) − 1. Fewer than about 60 makes every estimate unreliable.",
        ),
        Entry(
            "Expected return (E[r])",
            "The average return per period times the periods per year (e.g. average monthly return × 12). It is a " +
                "historical average, not a forecast, and is the noisiest input of all.",
        ),
        Entry(
            "Volatility (σ)",
            "The annualized standard deviation of returns: how much returns swing around their average. Periodic " +
                "standard deviation × √(periods per year). This is the measure of risk used throughout.",
        ),
        Entry(
            "Covariance and correlation",
            "How two assets move together. Correlation scales covariance to between −1 (always opposite) and +1 " +
                "(always together); 0 means unrelated. Low or negative correlations are what make diversification reduce risk.",
        ),
        Entry(
            "Sharpe ratio",
            "(E[r] − rf) / σ: the extra return over the risk-free rate per unit of volatility. Higher is better; it is " +
                "the slope of a line from the risk-free rate to the portfolio on the diagram.",
        ),
        Entry(
            "Tangency portfolio",
            "The combination of your assets with the highest possible Sharpe ratio. With short selling its weights are " +
                "Σ⁻¹(μ − rf), scaled to add up to 100%; without shorts the app finds the best long-only weights numerically.",
        ),
        Entry(
            "Efficient frontier",
            "The lowest volatility achievable for each level of expected return. The solid part, above the " +
                "minimum-variance point, is efficient; the dashed part below gives less return for the same risk.",
        ),
        Entry(
            "Capital Market Line (CML)",
            "The line E[r] = rf + Sharpe_T × σ from the risk-free rate through the tangency portfolio. Every point is a " +
                "mix of the two, and those mixes beat any other portfolio of the same risk. It assumes you can borrow at " +
                "the risk-free rate, which in practice costs more.",
        ),
        Entry(
            "Tangency share and risk-free share",
            "For a given A, the fraction of your money in the tangency portfolio and in the risk-free asset; they add up " +
                "to 100%. A tangency share above 100% means borrowing to invest more than you have.",
        ),
        Entry(
            "Verification",
            "At the tangency portfolio, (μᵢ − rf) / Cov(rᵢ, r_T) is the same for every asset: no shift between assets can " +
                "improve the Sharpe ratio. PASS means the computed weights satisfy this. It only applies with short selling.",
        ),
        Entry(
            "β tangency",
            "Cov(rᵢ, r_T) / Var(r_T): how strongly an asset moves with the tangency portfolio. Above 1 it amplifies the " +
                "portfolio's moves; below 1 it dampens them.",
        ),
        Entry(
            "Market beta",
            "Cov(rᵢ, r_m) / Var(r_m) against the market benchmark: a beta of 1.2 means the asset tended to move 1.2% for " +
                "each 1% move of the market. A portfolio's beta is the value-weighted average Σ wᵢ βᵢ.",
        ),
        Entry(
            "Bloomberg adjusted beta",
            "0.66 × β + 0.34. It pulls historical betas toward 1 because extreme estimates are partly noise and betas " +
                "drift toward the market average over time.",
        ),
        Entry(
            "Sharpe gap vs tangency",
            "The tangency portfolio's Sharpe ratio minus a portfolio's: how much risk-adjusted return that portfolio " +
                "leaves on the table, by these historical estimates.",
        ),
        Entry(
            "Capital allocation",
            "Target: money for each asset (capital × tangency share × weight). Shares: target ÷ last price, rounded down. " +
                "Cost: shares × price. Leftover: cash not spent because of rounding.",
        ),
    )

    private val portugueseParameters = listOf(
        Entry(
            "Tickers",
            "Os ativos analisados. Tickers da B3 precisam do sufixo .SA (PETR4.SA). Os preços são fechamentos do Yahoo Finance " +
                "ajustados por dividendos e desdobramentos, então os retornos incluem o que você teria recebido.",
        ),
        Entry(
            "Índice de referência",
            "O índice que representa \"o mercado\" no cálculo dos betas de mercado, ex. ^BVSP (Ibovespa) ou SPY. " +
                "Deixe em branco para não calcular betas de mercado.",
        ),
        Entry(
            "Taxa livre de risco",
            "O retorno anual de um ativo sem risco, como Selic/CDI ou um título público de curto prazo. Todo \"retorno " +
                "excedente\" abaixo é medido acima dela, e é onde começa a Linha de Mercado de Capitais. Com CDI ou Selic como " +
                "referência, o app usa a taxa anualizada mais recente do Banco Central antes do fim da janela; com um ticker de " +
                "juros do Yahoo (ex. ^IRX), o último fechamento desse juro. Escolha um prazo compatível com seu horizonte de investimento.",
        ),
        Entry(
            "Período",
            "O histórico de preços usado em todas as estimativas. A janela conta para trás a partir do último pregão do mês " +
                "anterior; Datas usa seu início e fim (ou o fechamento mais recente). Um período maior dá mais dados, mas mistura " +
                "condições de mercado antigas que podem não valer mais.",
        ),
        Entry(
            "Frequência dos retornos",
            "Com que frequência os preços são amostrados: diária (252 períodos por ano), semanal (52) ou mensal (12). Semanal e " +
                "mensal usam o último fechamento de cada semana ou mês. Frequência maior dá mais observações no mesmo período; " +
                "dados diários são mais ruidosos e podem subestimar a correlação entre ações pouco negociadas.",
        ),
        Entry(
            "Venda a descoberto",
            "Quando permitida, os pesos podem ser negativos: vender ações emprestadas para financiar posições maiores em outros " +
                "ativos. Quando proibida, todo peso é pelo menos 0%, que é como a maioria dos investidores pessoa física investe.",
        ),
        Entry(
            "Aversão ao risco (A)",
            "O quanto você não gosta de risco. A fatia ideal do seu dinheiro na carteira de tangência é " +
                "(E[r_T] − rf) / (A × σ_T²); o resto vai para o ativo livre de risco. A ≥ 5 é conservador, perto de 2 " +
                "moderado, 1 ou menos arrojado.",
        ),
        Entry(
            "Capital",
            "O valor que você quer investir. Ele é dividido entre o ativo livre de risco e a carteira de tangência (usando " +
                "A se definido, senão 100% na carteira de tangência) e convertido em ações inteiras ao último fechamento.",
        ),
        Entry(
            "Minha carteira e Carteira hipotética",
            "Carteiras para comparar com a carteira de tangência. As quantidades de ações viram pesos pelo valor de mercado " +
                "(ações × último preço ÷ total), não pelo número de ações.",
        ),
    )

    private val portugueseMetrics = listOf(
        Entry(
            "Observações",
            "O número de retornos na janela. Cada retorno é a variação de um preço para o seguinte: " +
                "P(t) / P(t−1) − 1. Menos de cerca de 60 deixa todas as estimativas pouco confiáveis.",
        ),
        Entry(
            "Retorno esperado (E[r])",
            "O retorno médio por período vezes os períodos por ano (ex. retorno médio mensal × 12). É uma média " +
                "histórica, não uma previsão, e é o dado mais ruidoso de todos.",
        ),
        Entry(
            "Volatilidade (σ)",
            "O desvio-padrão anualizado dos retornos: o quanto os retornos oscilam em torno da média. Desvio-padrão " +
                "do período × √(períodos por ano). É a medida de risco usada em todo o app.",
        ),
        Entry(
            "Covariância e correlação",
            "Como dois ativos se movem juntos. A correlação escala a covariância entre −1 (sempre opostos) e +1 " +
                "(sempre juntos); 0 significa sem relação. Correlações baixas ou negativas são o que faz a diversificação reduzir o risco.",
        ),
        Entry(
            "Índice de Sharpe",
            "(E[r] − rf) / σ: o retorno extra acima da taxa livre de risco por unidade de volatilidade. Quanto maior, melhor; é " +
                "a inclinação da reta que vai da taxa livre de risco até a carteira no diagrama.",
        ),
        Entry(
            "Carteira de tangência",
            "A combinação dos seus ativos com o maior índice de Sharpe possível. Com venda a descoberto os pesos são " +
                "Σ⁻¹(μ − rf), escalados para somar 100%; sem vendas a descoberto o app encontra numericamente os melhores pesos só comprados.",
        ),
        Entry(
            "Fronteira eficiente",
            "A menor volatilidade possível para cada nível de retorno esperado. A parte contínua, acima do ponto de " +
                "variância mínima, é eficiente; a parte tracejada abaixo dá menos retorno para o mesmo risco.",
        ),
        Entry(
            "Linha de Mercado de Capitais (LMC)",
            "A reta E[r] = rf + Sharpe_T × σ da taxa livre de risco até a carteira de tangência. Cada ponto é uma " +
                "mistura das duas, e essas misturas superam qualquer outra carteira de mesmo risco. Ela supõe que você pode tomar " +
                "emprestado à taxa livre de risco, o que na prática custa mais.",
        ),
        Entry(
            "Fatia de tangência e fatia livre de risco",
            "Para um dado A, a fração do seu dinheiro na carteira de tangência e no ativo livre de risco; elas somam " +
                "100%. Uma fatia de tangência acima de 100% significa tomar emprestado para investir mais do que você tem.",
        ),
        Entry(
            "Verificação",
            "Na carteira de tangência, (μᵢ − rf) / Cov(rᵢ, r_T) é igual para todos os ativos: nenhuma troca entre ativos " +
                "melhora o índice de Sharpe. OK significa que os pesos calculados satisfazem isso. Só se aplica com venda a descoberto.",
        ),
        Entry(
            "β tangência",
            "Cov(rᵢ, r_T) / Var(r_T): o quanto um ativo se move junto com a carteira de tangência. Acima de 1 ele amplifica " +
                "os movimentos da carteira; abaixo de 1 ele os amortece.",
        ),
        Entry(
            "Beta de mercado",
            "Cov(rᵢ, r_m) / Var(r_m) em relação ao índice de referência: um beta de 1,2 significa que o ativo tendeu a variar 1,2% " +
                "a cada 1% do mercado. O beta de uma carteira é a média ponderada por valor Σ wᵢ βᵢ.",
        ),
        Entry(
            "Beta ajustado da Bloomberg",
            "0,66 × β + 0,34. Ele puxa os betas históricos em direção a 1 porque estimativas extremas são em parte ruído e os betas " +
                "tendem à média do mercado com o tempo.",
        ),
        Entry(
            "Diferença de Sharpe vs tangência",
            "O índice de Sharpe da carteira de tangência menos o de uma carteira: quanto retorno ajustado ao risco essa carteira " +
                "deixa na mesa, por essas estimativas históricas.",
        ),
        Entry(
            "Alocação do capital",
            "Alvo: dinheiro para cada ativo (capital × fatia de tangência × peso). Ações: alvo ÷ último preço, arredondado para baixo. " +
                "Custo: ações × preço. Sobra: dinheiro não gasto por causa do arredondamento.",
        ),
    )
}
