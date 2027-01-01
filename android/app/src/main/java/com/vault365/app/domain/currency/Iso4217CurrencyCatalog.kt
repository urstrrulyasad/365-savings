package com.vault365.app.domain.currency

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

data class Iso4217Currency(
    val code: String,
    val displayName: String,
    val symbol: String,
    val defaultFractionDigits: Int,
)

object Iso4217CurrencyCatalog {

    private val popularCodes = listOf(
        "INR", "USD", "EUR", "GBP", "AED", "SAR", "JPY",
        "CAD", "AUD", "SGD", "CHF", "CNY", "PKR", "BDT",
    )

    fun allCurrencies(locale: Locale = Locale.getDefault()): List<Iso4217Currency> {
        val available = Currency.getAvailableCurrencies()
            .filter { it.currencyCode.length == 3 && it.defaultFractionDigits >= 0 }
            .map { currency ->
                Iso4217Currency(
                    code = currency.currencyCode,
                    displayName = currency.getDisplayName(locale).ifBlank { currency.currencyCode },
                    symbol = currency.getSymbol(locale),
                    defaultFractionDigits = currency.defaultFractionDigits.coerceAtLeast(0),
                )
            }
            .associateBy { it.code }

        val popular = popularCodes.mapNotNull { available[it] }
        val others = available.values
            .filterNot { it.code in popularCodes }
            .sortedBy { it.code }

        return popular + others
    }

    fun isValidIso4217(code: String): Boolean {
        return runCatching {
            val c = Currency.getInstance(code.uppercase(Locale.ROOT))
            c.currencyCode.length == 3 && c.defaultFractionDigits >= 0
        }.getOrDefault(false)
    }

    fun resolveCurrency(code: String, locale: Locale = Locale.getDefault()): Iso4217Currency {
        val normalized = code.uppercase(Locale.ROOT)
        val currency = runCatching { Currency.getInstance(normalized) }
            .getOrElse { Currency.getInstance("INR") }
        val fractionDigits = currency.defaultFractionDigits.coerceAtLeast(0)
        return Iso4217Currency(
            code = currency.currencyCode,
            displayName = currency.getDisplayName(locale).ifBlank { currency.currencyCode },
            symbol = currency.getSymbol(locale),
            defaultFractionDigits = fractionDigits,
        )
    }

    fun formatWholeUnits(
        amountUnits: Long,
        currencyCode: String,
        locale: Locale = defaultLocaleForCurrency(currencyCode, Locale.getDefault()),
        showDecimalsWhenWhole: Boolean = false,
    ): String {
        val currency = runCatching { Currency.getInstance(currencyCode.uppercase(Locale.ROOT)) }
            .getOrElse { Currency.getInstance("INR") }
        val formatter = NumberFormat.getCurrencyInstance(locale)
        formatter.currency = currency
        val fractionDigits = currency.defaultFractionDigits.coerceAtLeast(0)
        if (fractionDigits == 0 || !showDecimalsWhenWhole) {
            formatter.maximumFractionDigits = 0
            formatter.minimumFractionDigits = 0
        } else {
            formatter.maximumFractionDigits = fractionDigits
            formatter.minimumFractionDigits = fractionDigits
        }
        return formatter.format(BigDecimal.valueOf(amountUnits))
    }

    fun formatExactDecimal(
        amount: BigDecimal,
        currencyCode: String,
        locale: Locale = defaultLocaleForCurrency(currencyCode, Locale.getDefault()),
    ): String {
        val currency = runCatching { Currency.getInstance(currencyCode.uppercase(Locale.ROOT)) }
            .getOrElse { Currency.getInstance("INR") }
        val formatter = NumberFormat.getCurrencyInstance(locale)
        formatter.currency = currency
        val fractionDigits = currency.defaultFractionDigits.coerceAtLeast(0)
        formatter.maximumFractionDigits = fractionDigits
        formatter.minimumFractionDigits = fractionDigits
        return formatter.format(amount)
    }

    fun toMinorUnits(wholeUnits: Long, currencyCode: String): Long {
        val currency = runCatching { Currency.getInstance(currencyCode.uppercase(Locale.ROOT)) }
            .getOrElse { Currency.getInstance("INR") }
        val digits = currency.defaultFractionDigits.coerceAtLeast(0)
        var multiplier = 1L
        repeat(digits) { multiplier *= 10L }
        return Math.multiplyExact(wholeUnits, multiplier)
    }

    private fun defaultLocaleForCurrency(currencyCode: String, fallback: Locale): Locale {
        return when (currencyCode.uppercase(Locale.ROOT)) {
            "INR" -> Locale("en", "IN")
            "USD" -> Locale.US
            "GBP" -> Locale.UK
            "JPY" -> Locale.JAPAN
            "EUR" -> Locale.GERMANY
            else -> fallback
        }
    }
}
