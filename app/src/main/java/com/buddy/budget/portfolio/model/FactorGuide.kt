package com.buddy.budget.portfolio.model

import com.buddy.budget.i18n.AppLanguage
import com.buddy.budget.i18n.Language
import com.buddy.budget.portfolio.model.Glossary.Entry

/**
 * Each factor explained from scratch, with one invented company worked through every metric. The premiums are the US
 * averages for 1927-2015 quoted in the book.
 */
object FactorGuide {

    val sections: List<Pair<String, List<Entry>>> get() = if (AppLanguage.current == Language.PT) portuguese else english

    private val english = listOf(
        "The example company" to listOf(
            Entry(
                "ACME3 (invented)",
                "Price R$ 20, 100 million shares. In the last 12 months: revenue R$ 1,500M, gross profit R$ 600M, EBIT (operating " +
                    "profit) R$ 300M, net profit R$ 200M. On its latest balance sheet: assets R$ 2,000M, equity R$ 1,000M, net debt " +
                    "R$ 400M, cash R$ 300M, owed to suppliers R$ 200M.",
            ),
            Entry(
                "Where the numbers come from",
                "Profits cover the last 12 months, so every season counts once. Assets, equity and debt are a photo taken on " +
                    "the date of the latest balance sheet. Prices in the ratios are the previous close.",
            ),
        ),
        "Value (V): is it cheap?" to listOf(
            Entry(
                "The idea",
                "Pay little for what the company earns and owns. Like buying a shop: for the same profit, the one with the lower " +
                    "asking price is the better deal. In the book, cheap stocks returned 4.8% a year more than expensive ones.",
            ),
            Entry(
                "Why it may work",
                "Cheap companies are often in trouble, so investors want more return to hold them. People also expect too much of " +
                    "popular growth companies and too little of dull ones.",
            ),
            Entry("Earnings yield (E/P)", "12-month net profit ÷ market value: 200 ÷ 2,000 = 10%. Each R$ 100 of stock earned R$ 10."),
            Entry("Book-to-price (B/P)", "Equity ÷ market value: 1,000 ÷ 2,000 = 50%. Each R$ 1 of stock has R$ 0.50 of equity behind it."),
            Entry(
                "EBIT/EV",
                "12-month operating profit ÷ (market value + net debt): 300 ÷ 2,400 = 12.5%. Counting the debt stops an indebted " +
                    "company from looking cheap just because its market value is small.",
            ),
            Entry(
                "The score",
                "If ACME3 is cheaper than 70%, 50% and 60% of the liquid stocks on the three, V = (0.70 + 0.50 + 0.60) ÷ 3 = 0.60.",
            ),
            Entry("Watch out", "A stock can be cheap for a good reason, such as falling profits. A one-off gain also makes E/P look better than it is."),
        ),
        "Profitability/quality (P): is it a good business?" to listOf(
            Entry(
                "The idea",
                "Prefer companies that earn a lot from what they own, without leaning on debt. Two bakeries with the same oven: the " +
                    "better one makes more money with it. In the book, the most profitable companies returned 3.1% a year more than the least.",
            ),
            Entry("Why it may work", "Analysts and investors seem to give too little credit to profits that are already there. It also balances value, which alone can pick weak companies."),
            Entry("Gross profit / assets (GP/A)", "12-month gross profit ÷ assets: 600 ÷ 2,000 = 30%. Each R$ 100 of assets brought in R$ 30 before overheads."),
            Entry("ROE", "12-month net profit ÷ equity: 200 ÷ 1,000 = 20%. The shareholders' R$ 100 earned R$ 20."),
            Entry(
                "ROIC",
                "12-month operating profit ÷ (assets − suppliers − cash): 300 ÷ 1,500 = 20%. The return on all the money at work, " +
                    "whether from shareholders or lenders.",
            ),
            Entry("Net debt / equity", "400 ÷ 1,000 = 0.40, or R$ 0.40 of debt per R$ 1 of equity. Here lower scores higher."),
            Entry("The score", "If ACME3 scores 0.75, 0.80, 0.70 and 0.55 on the four, P = 2.80 ÷ 4 = 0.70."),
            Entry("Watch out", "Debt raises ROE without making the business better, which is why ROIC and net debt are there too. Banks are scored on ROE only."),
        ),
        "Size (S): is it small?" to listOf(
            Entry(
                "The idea",
                "Smaller companies have tended to return more than giants: 3.3% a year in the book, one of the weaker and less " +
                    "steady premiums.",
            ),
            Entry("Why it may work", "Small companies are riskier: less capital, harder access to credit, less steady profits, and shares that cost more to trade."),
            Entry("Market value", "Price × shares: R$ 20 × 100 million = R$ 2 billion. It moves with the price every day."),
            Entry("The score", "If ACME3 is smaller than 40% of the liquid stocks, S = 0.40. A giant scores near 0."),
            Entry("Watch out", "Small is not good by itself: it works best in a company that also scores well on value and profitability."),
        ),
        "Momentum (M): has it been beating the market?" to listOf(
            Entry(
                "The idea",
                "Stocks that did well in recent months tend to keep doing well for a while, and losers to keep losing. It is the " +
                    "book's largest stock premium, 9.6% a year.",
            ),
            Entry("Why it may work", "News takes time to reach prices: investors sell winners too soon to lock in gains and hold losers hoping to break even."),
            Entry(
                "12-1 return",
                "The return of the last 12 completed months leaving out the latest one, which often reverses. Throughout December " +
                    "2026 it runs from the end of November 2025 to the end of October 2026. If ACME3 went from R$ 16.00 to R$ 19.20, " +
                    "dividends included, that is +20%.",
            ),
            Entry("The score", "0.5 + ACME3's return − the Ibovespa's, between 0 and 1. If the Ibovespa rose 12%, M = 0.5 + 0.20 − 0.12 = 0.58."),
            Entry("Watch out", "It can turn suddenly, mostly when the market rebounds after a big fall. That is why it is only one of four factors."),
        ),
        "Putting it together" to listOf(
            Entry("Final score", "The average of the four: (0.60 + 0.70 + 0.40 + 0.58) ÷ 4 = 0.57."),
            Entry(
                "Target weight",
                "Scores are squared so higher ones get clearly more: 0.57² = 0.325. If your stocks' squared scores add up to 1.62, " +
                    "ACME3's target is 0.325 ÷ 1.62 = 20% of the portfolio. If it is at 15% today, " +
                    "it is below target and may get part of this month's money.",
            ),
            Entry(
                "Why use all four",
                "Each factor has bad years, but rarely all at once: value often buys what fell while momentum buys what rose. " +
                    "Past premiums are no promise, and these come from the US.",
            ),
        ),
    )

    private val portuguese = listOf(
        "A empresa do exemplo" to listOf(
            Entry(
                "ACME3 (inventada)",
                "Preço R$ 20, 100 milhões de ações. Nos últimos 12 meses: receita R$ 1.500 mi, lucro bruto R$ 600 mi, EBIT (lucro " +
                    "operacional) R$ 300 mi, lucro líquido R$ 200 mi. No último balanço: ativos R$ 2.000 mi, patrimônio R$ 1.000 mi, " +
                    "dívida líquida R$ 400 mi, caixa R$ 300 mi, dívida com fornecedores R$ 200 mi.",
            ),
            Entry(
                "De onde vêm os números",
                "Os lucros são dos últimos 12 meses, então cada época do ano conta uma vez. Ativos, patrimônio e dívida são uma foto " +
                    "tirada na data do último balanço. O preço usado nos indicadores é o fechamento anterior.",
            ),
        ),
        "Valor (V): está barata?" to listOf(
            Entry(
                "A ideia",
                "Pagar pouco pelo que a empresa lucra e possui. É como comprar uma loja: com o mesmo lucro, a que custa menos é o " +
                    "melhor negócio. No livro, as ações baratas renderam 4,8% ao ano a mais que as caras.",
            ),
            Entry(
                "Por que pode funcionar",
                "Empresas baratas muitas vezes estão com problemas, então os investidores exigem mais retorno para tê-las. As pessoas " +
                    "também esperam demais das empresas da moda e de menos das sem graça.",
            ),
            Entry("Lucro/preço (E/P)", "Lucro líquido de 12 meses ÷ valor de mercado: 200 ÷ 2.000 = 10%. Cada R$ 100 em ações lucrou R$ 10."),
            Entry("Patrimônio/preço (B/P)", "Patrimônio ÷ valor de mercado: 1.000 ÷ 2.000 = 50%. Cada R$ 1 em ações tem R$ 0,50 de patrimônio por trás."),
            Entry(
                "EBIT/EV",
                "Lucro operacional de 12 meses ÷ (valor de mercado + dívida líquida): 300 ÷ 2.400 = 12,5%. Contar a dívida evita que " +
                    "uma empresa endividada pareça barata só porque o valor de mercado é pequeno.",
            ),
            Entry(
                "A nota",
                "Se a ACME3 é mais barata que 70%, 50% e 60% das ações líquidas nos três, V = (0,70 + 0,50 + 0,60) ÷ 3 = 0,60.",
            ),
            Entry("Cuidado", "Uma ação pode estar barata por um bom motivo, como lucros em queda. Um ganho único também faz o E/P parecer melhor do que é."),
        ),
        "Rentabilidade/qualidade (P): é um bom negócio?" to listOf(
            Entry(
                "A ideia",
                "Preferir empresas que lucram muito com o que possuem, sem depender de dívida. Duas padarias com o mesmo forno: a melhor " +
                    "ganha mais dinheiro com ele. No livro, as empresas mais rentáveis renderam 3,1% ao ano a mais que as menos rentáveis.",
            ),
            Entry("Por que pode funcionar", "Analistas e investidores parecem dar pouco crédito a lucros que já existem. Também equilibra o valor, que sozinho pode escolher empresas fracas."),
            Entry("Lucro bruto / ativos (GP/A)", "Lucro bruto de 12 meses ÷ ativos: 600 ÷ 2.000 = 30%. Cada R$ 100 em ativos trouxe R$ 30 antes das despesas."),
            Entry("ROE", "Lucro líquido de 12 meses ÷ patrimônio: 200 ÷ 1.000 = 20%. Cada R$ 100 dos acionistas lucrou R$ 20."),
            Entry(
                "ROIC",
                "Lucro operacional de 12 meses ÷ (ativos − fornecedores − caixa): 300 ÷ 1.500 = 20%. O retorno de todo o dinheiro em " +
                    "uso, seja dos acionistas ou dos credores.",
            ),
            Entry("Dívida líquida / patrimônio", "400 ÷ 1.000 = 0,40, ou R$ 0,40 de dívida por R$ 1 de patrimônio. Aqui, menor tem nota maior."),
            Entry("A nota", "Se a ACME3 tira 0,75, 0,80, 0,70 e 0,55 nos quatro, P = 2,80 ÷ 4 = 0,70."),
            Entry("Cuidado", "Dívida aumenta o ROE sem melhorar o negócio, por isso o ROIC e a dívida líquida também entram. Bancos são avaliados só pelo ROE."),
        ),
        "Tamanho (S): é pequena?" to listOf(
            Entry(
                "A ideia",
                "Empresas menores tenderam a render mais que as gigantes: 3,3% ao ano no livro, um dos prêmios mais fracos e menos " +
                    "constantes.",
            ),
            Entry("Por que pode funcionar", "Empresas pequenas são mais arriscadas: menos capital, crédito mais difícil, lucros menos estáveis e ações mais caras de negociar."),
            Entry("Valor de mercado", "Preço × ações: R$ 20 × 100 milhões = R$ 2 bilhões. Muda com o preço todos os dias."),
            Entry("A nota", "Se a ACME3 é menor que 40% das ações líquidas, S = 0,40. Uma gigante fica perto de 0."),
            Entry("Cuidado", "Ser pequena não é bom por si só: funciona melhor em uma empresa que também vai bem em valor e rentabilidade."),
        ),
        "Momento (M): vem superando o mercado?" to listOf(
            Entry(
                "A ideia",
                "Ações que foram bem nos últimos meses tendem a continuar bem por um tempo, e as que foram mal, a continuar mal. É o " +
                    "maior prêmio de ações do livro, 9,6% ao ano.",
            ),
            Entry("Por que pode funcionar", "As notícias demoram a chegar aos preços: investidores vendem as vencedoras cedo demais para garantir o ganho e seguram as perdedoras esperando empatar."),
            Entry(
                "Retorno 12-1",
                "O retorno dos últimos 12 meses completos sem o mais recente, que costuma se reverter. Durante todo dezembro de 2026, " +
                    "vai do fim de novembro de 2025 ao fim de outubro de 2026. Se a ACME3 foi de R$ 16,00 a R$ 19,20, com dividendos, " +
                    "são +20%.",
            ),
            Entry("A nota", "0,5 + o retorno da ACME3 − o do Ibovespa, entre 0 e 1. Se o Ibovespa subiu 12%, M = 0,5 + 0,20 − 0,12 = 0,58."),
            Entry("Cuidado", "Pode virar de repente, principalmente quando o mercado se recupera de uma grande queda. Por isso é só um dos quatro fatores."),
        ),
        "Juntando tudo" to listOf(
            Entry("Nota final", "A média dos quatro: (0,60 + 0,70 + 0,40 + 0,58) ÷ 4 = 0,57."),
            Entry(
                "Peso alvo",
                "As notas são elevadas ao quadrado para as maiores receberem bem mais: 0,57² = 0,325. Se os quadrados das notas das suas " +
                    "ações somam 1,62, o alvo da ACME3 é 0,325 ÷ 1,62 = 20% da carteira. Se hoje ela está com 15%, está " +
                    "abaixo do alvo e pode receber parte do dinheiro do mês.",
            ),
            Entry(
                "Por que usar os quatro",
                "Cada fator tem anos ruins, mas raramente todos juntos: valor costuma comprar o que caiu, e momento, o que subiu. " +
                    "Prêmios passados não são promessa, e estes são dos Estados Unidos.",
            ),
        ),
    )
}
