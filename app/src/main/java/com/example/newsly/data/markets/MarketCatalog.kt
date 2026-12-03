package com.example.newsly.data.markets

import java.util.Currency
import java.util.Locale

/** Which instruments the Markets tab shows, and how to localise them. Symbols are Yahoo Finance's. */
object MarketCatalog {
    const val GOLD = "GC=F"
    const val SILVER = "SI=F"
    const val GOLD_SPOT = "XAU"
    const val SILVER_SPOT = "XAG"
    const val DOLLAR_INDEX = "DX-Y.NYB"
    const val TROY_OUNCE_GRAMS = 31.1035

    val world = listOf(
        "^GSPC" to "S&P 500",
        "^IXIC" to "Nasdaq",
        "^DJI" to "Dow Jones",
        "^FTSE" to "FTSE 100",
        "^GDAXI" to "DAX",
        "^N225" to "Nikkei 225",
        "000001.SS" to "Shanghai Composite",
        "^HSI" to "Hang Seng",
        "^BSESN" to "Sensex",
    )

    val crypto = listOf(
        "BTC-USD" to "Bitcoin",
        "ETH-USD" to "Ethereum",
        "BNB-USD" to "BNB",
        "SOL-USD" to "Solana",
        "XRP-USD" to "XRP",
        "DOGE-USD" to "Dogecoin",
        "ADA-USD" to "Cardano",
        "TRX-USD" to "TRON",
    )

    /** Main stock index per country. Bangladesh (DSEX) comes from the DSE site instead. */
    private val localIndex = mapOf(
        "US" to ("^GSPC" to "S&P 500"),
        "IN" to ("^BSESN" to "Sensex"),
        "JP" to ("^N225" to "Nikkei 225"),
        "GB" to ("^FTSE" to "FTSE 100"),
        "DE" to ("^GDAXI" to "DAX"),
        "FR" to ("^FCHI" to "CAC 40"),
        "CN" to ("000001.SS" to "Shanghai Composite"),
        "HK" to ("^HSI" to "Hang Seng"),
        "KR" to ("^KS11" to "KOSPI"),
        "TW" to ("^TWII" to "Taiwan Weighted"),
        "AU" to ("^AXJO" to "S&P/ASX 200"),
        "NZ" to ("^NZ50" to "NZX 50"),
        "CA" to ("^GSPTSE" to "S&P/TSX Composite"),
        "BR" to ("^BVSP" to "Bovespa"),
        "MX" to ("^MXX" to "IPC Mexico"),
        "AR" to ("^MERV" to "Merval"),
        "SG" to ("^STI" to "Straits Times"),
        "ID" to ("^JKSE" to "IDX Composite"),
        "MY" to ("^KLSE" to "FTSE Bursa Malaysia KLCI"),
        "TH" to ("^SET.BK" to "SET"),
        "PH" to ("PSEI.PS" to "PSEi"),
        "SA" to ("^TASI.SR" to "Tadawul All Share"),
        "TR" to ("XU100.IS" to "BIST 100"),
        "IL" to ("^TA125.TA" to "TA-125"),
        "EG" to ("^CASE30" to "EGX 30"),
        "CH" to ("^SSMI" to "SMI"),
        "NL" to ("^AEX" to "AEX"),
        "ES" to ("^IBEX" to "IBEX 35"),
        "IT" to ("FTSEMIB.MI" to "FTSE MIB"),
    )

    /** Further indices worth showing for a few big markets. */
    private val moreLocal = mapOf(
        "US" to listOf("^IXIC" to "Nasdaq", "^DJI" to "Dow Jones"),
        "IN" to listOf("^NSEI" to "Nifty 50"),
    )

    fun localIndicesFor(countryCode: String): List<Pair<String, String>> {
        val cc = countryCode.uppercase()
        return listOfNotNull(localIndex[cc]) + moreLocal[cc].orEmpty()
    }

    /**
     * Currencies worth more than a dollar are quoted the other way round where they're used
     * ("£1 = $1.31", not "$1 = £0.76").
     */
    private val quotedAgainstUsd = setOf("GBP", "EUR", "CHF", "KWD", "BHD", "OMR", "JOD")

    fun quotedAgainstUsd(currency: String) = currency in quotedAgainstUsd

    fun currencyFor(countryCode: String): String =
        runCatching { Currency.getInstance(Locale("", countryCode.uppercase())).currencyCode }.getOrNull() ?: "USD"

    /** Yahoo symbol for "1 USD in [currency]", e.g. BDT=X. */
    fun usdTo(currency: String) = "$currency=X"

    /** Yahoo symbol for "1 [currency] in USD", e.g. GBPUSD=X. */
    fun inUsd(currency: String) = "${currency}USD=X"

    /** Traditional unit for gold and silver where it's commonly used: (name, grams). */
    fun traditionalUnit(countryCode: String): Pair<String, Double>? = when (countryCode.uppercase()) {
        "BD" -> "bhori" to 11.664
        "IN", "PK", "NP" -> "tola" to 11.664
        else -> null
    }
}
