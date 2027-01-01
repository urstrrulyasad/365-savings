package com.vault365.app

import com.google.common.truth.Truth.assertThat
import com.vault365.app.domain.model.CashMatcherResult
import com.vault365.app.domain.usecase.CashMatcherSubsetSumUseCase
import org.junit.Test

class CashMatcherSubsetSumTest {

    private val solver = CashMatcherSubsetSumUseCase()

    @Test
    fun `finds valid combinations for 400 without exceeding 365 per tile`() {
        val allUnpaid = (1..365).toList()
        val result = solver(requestedAmount = 400L, unpaidNumbers = allUnpaid)

        assertThat(result).isInstanceOf(CashMatcherResult.ExactMatches::class.java)
        val matches = (result as CashMatcherResult.ExactMatches).solutions
        assertThat(matches).isNotEmpty()
        matches.forEach { option ->
            assertThat(option.totalUnits).isEqualTo(400L)
            assertThat(option.numbers.sum().toLong()).isEqualTo(400L)
            assertThat(option.numbers.distinct()).hasSize(option.numbers.size)
            assertThat(option.numbers.all { it in 1..365 }).isTrue()
        }
        // Fewest-number exact match for 400 must use 2 numbers (e.g., 365 + 35)
        assertThat(matches.first().count).isEqualTo(2)
    }

    @Test
    fun `supports combinations requiring more than 8 numbers`() {
        // Unpaid numbers 1..15 sum to 120 (15 numbers required!)
        val unpaid = (1..15).toList()
        val result = solver(requestedAmount = 120L, unpaidNumbers = unpaid)

        assertThat(result).isInstanceOf(CashMatcherResult.ExactMatches::class.java)
        val matches = (result as CashMatcherResult.ExactMatches).solutions
        assertThat(matches).hasSize(1)
        assertThat(matches.first().numbers).hasSize(15)
        assertThat(matches.first().numbers.sum()).isEqualTo(120)
    }

    @Test
    fun `excludes paid numbers from suggestions`() {
        val unpaid = (1..365).filterNot { it == 365 || it == 35 }
        val result = solver(requestedAmount = 400L, unpaidNumbers = unpaid)

        val solutions = when (result) {
            is CashMatcherResult.ExactMatches -> result.solutions
            is CashMatcherResult.PartialMatches -> result.solutions
            else -> emptyList()
        }
        assertThat(solutions).isNotEmpty()
        solutions.forEach { option ->
            assertThat(option.numbers).doesNotContain(365)
            assertThat(option.numbers).doesNotContain(35)
            assertThat(option.numbers.sum().toLong()).isEqualTo(400L)
        }
    }

    @Test
    fun `returns NoExactCombination only when mathematically impossible`() {
        val unpaid = listOf(100, 200, 300)
        val result = solver(requestedAmount = 150L, unpaidNumbers = unpaid)

        assertThat(result).isInstanceOf(CashMatcherResult.NoExactCombination::class.java)
    }

    @Test
    fun `returns BudgetExhausted instead of false NoExactCombination when Stage 1 budget expires`() {
        val unpaid = (1..365).toList()
        val result = solver(
            requestedAmount = 400L,
            unpaidNumbers = unpaid,
            config = CashMatcherSubsetSumUseCase.SolverConfig(stage1BudgetMs = 0L),
        )

        assertThat(result).isInstanceOf(CashMatcherResult.BudgetExhausted::class.java)
    }
}
