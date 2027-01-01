package com.vault365.app.domain.model

data class CashMatchOption(
    val id: String,
    val numbers: List<Int>,
    val totalUnits: Long,
    val strategyLabel: String,
) {
    val count: Int get() = numbers.size
}

sealed interface CashMatcherResult {
    data class ExactMatches(
        val solutions: List<CashMatchOption>,
        val searchExhaustive: Boolean = true,
    ) : CashMatcherResult

    data class PartialMatches(
        val solutions: List<CashMatchOption>,
        val budgetReached: Boolean = true,
    ) : CashMatcherResult

    data class NoExactCombination(
        val requestedAmount: Long,
        val unpaidTotal: Long,
        val reason: String,
    ) : CashMatcherResult

    data class BudgetExhausted(
        val requestedAmount: Long,
        val reason: String,
    ) : CashMatcherResult

    data class InvalidAmount(
        val message: String,
    ) : CashMatcherResult
}
