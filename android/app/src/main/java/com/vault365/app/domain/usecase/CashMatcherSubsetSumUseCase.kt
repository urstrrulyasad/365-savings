package com.vault365.app.domain.usecase

import com.vault365.app.domain.model.CashMatchOption
import com.vault365.app.domain.model.CashMatcherResult
import javax.inject.Inject
import kotlin.math.min

/**
 * Exact bounded subset-sum solver for unpaid challenge numbers (1..365).
 *
 * Supports combinations of ANY cardinality (1..365) with zero artificial cap.
 * Uses Stage 1 packed-bitset DP for mathematical feasibility + min-count DP
 * within a best-effort performance budget, followed by Stage 2 DP-oracle-guided
 * extraction for diverse solutions prioritizing fewer numbers.
 */
class CashMatcherSubsetSumUseCase @Inject constructor() {

    data class SolverConfig(
        val maxSolutions: Int = 6,
        val stage1BudgetMs: Long = 200L,
        val totalBudgetMs: Long = 350L,
        val maxBacktrackSteps: Int = 30_000,
    )

    operator fun invoke(
        requestedAmount: Long,
        unpaidNumbers: List<Int>,
        config: SolverConfig = SolverConfig(),
    ): CashMatcherResult {
        if (requestedAmount <= 0L) {
            return CashMatcherResult.InvalidAmount("Enter a whole amount greater than 0.")
        }

        val candidates = unpaidNumbers
            .asSequence()
            .filter { it in 1..365 && it.toLong() <= requestedAmount }
            .distinct()
            .sorted()
            .toList()

        val unpaidTotal = unpaidNumbers.asSequence().filter { it in 1..365 }.distinct().sumOf { it.toLong() }
        if (candidates.isEmpty() || requestedAmount > unpaidTotal) {
            return CashMatcherResult.NoExactCombination(
                requestedAmount = requestedAmount,
                unpaidTotal = unpaidTotal,
                reason = if (requestedAmount > unpaidTotal) {
                    "Requested amount exceeds your remaining unpaid target."
                } else {
                    "No unpaid numbers are small enough to combine for this amount."
                },
            )
        }

        // Safe cast because requestedAmount <= unpaidTotal <= 66_795
        val target = requestedAmount.toInt()
        val candidateTotal = candidates.sum()
        if (candidateTotal < target) {
            return CashMatcherResult.NoExactCombination(
                requestedAmount = requestedAmount,
                unpaidTotal = unpaidTotal,
                reason = "No exact combination exists among currently unpaid numbers.",
            )
        }

        val startNs = System.nanoTime()
        val stage1DeadlineNs = startNs + config.stage1BudgetMs * 1_000_000L
        val totalDeadlineNs = startNs + config.totalBudgetMs * 1_000_000L

        val n = candidates.size
        val words = (target ushr 6) + 1
        // Worst-case memory: 365 * 1044 * 8 bytes ~= 3.05 MB
        val snapshots = Array(n) { LongArray(words) }
        val reach = LongArray(words)
        reach[0] = 1L

        val minCount = IntArray(target + 1) { INF }
        minCount[0] = 0
        var minCountCompleted = true

        var runningSum = 0
        for (i in 0 until n) {
            if (config.stage1BudgetMs <= 0L || System.nanoTime() > stage1DeadlineNs) {
                return CashMatcherResult.BudgetExhausted(
                    requestedAmount = requestedAmount,
                    reason = "Performance budget reached before feasibility could be determined. Try a smaller amount or pick numbers manually.",
                )
            }

            val v = candidates[i]
            runningSum = min(target, runningSum + v)

            // Exact bitset reachability update: reach |= (reach << v) masked to target
            shiftOrMasked(reach, v, target)
            reach.copyInto(snapshots[i])

            if (minCountCompleted) {
                for (s in runningSum downTo v) {
                    val prev = minCount[s - v]
                    if (prev != INF && prev + 1 < minCount[s]) {
                        minCount[s] = prev + 1
                    }
                }
                if (System.nanoTime() > stage1DeadlineNs) {
                    // Feasibility bitset still continues cleanly if we skip minCount for remaining items
                    minCountCompleted = false
                }
            }
        }

        if (!testBit(reach, target)) {
            return CashMatcherResult.NoExactCombination(
                requestedAmount = requestedAmount,
                unpaidTotal = unpaidTotal,
                reason = "No exact combination of currently unpaid numbers adds up to this amount.",
            )
        }

        // Stage 2: Extract diverse exact solutions guided by the exact bitset oracle
        val results = LinkedHashMap<List<Int>, CashMatchOption>()
        var budgetReached = false
        var steps = 0

        fun addSolution(nums: List<Int>, label: String) {
            val sorted = nums.sortedDescending()
            if (sorted !in results && sorted.sum().toLong() == requestedAmount) {
                results[sorted] = CashMatchOption(
                    id = sorted.joinToString("-"),
                    numbers = sorted,
                    totalUnits = requestedAmount,
                    strategyLabel = label,
                )
            }
        }

        // 1. Direct single-number exact match if available (e.g., 54 -> [54])
        if (target <= 365 && candidates.binarySearch(target) >= 0) {
            addSolution(listOf(target), "Exact single number")
        }

        // 2. Optimal fewest-number solution from minCount DP (if minCount finished)
        if (minCountCompleted && minCount[target] != INF && results.size < config.maxSolutions) {
            val optimal = reconstructOptimalFewest(
                candidates = candidates,
                snapshots = snapshots,
                minCount = minCount,
                target = target,
            )
            if (optimal != null) {
                val label = if (optimal.size == 1) "Exact single number" else "Fewest numbers (${optimal.size})"
                addSolution(optimal, label)
            }
        }

        // 3. Largest-first greedy via exact snapshots oracle (clears high-value tiles first)
        if (results.size < config.maxSolutions) {
            reconstructOracleGreedy(candidates, snapshots, target, preferHigh = true)?.let { combo ->
                addSolution(combo, "Largest tiles first (${combo.size})")
            }
        }

        // 4. Smallest-first greedy via exact snapshots oracle (clears many small numbers of any length)
        if (results.size < config.maxSolutions) {
            reconstructOracleGreedy(candidates, snapshots, target, preferHigh = false)?.let { combo ->
                addSolution(combo, "Clear smaller tiles (${combo.size})")
            }
        }

        // 5. Additional diverse exact combinations via oracle-guided bounded search
        if (results.size < config.maxSolutions) {
            val current = mutableListOf<Int>()

            fun dfs(idx: Int, rem: Int, preferHighBranch: Boolean) {
                if (results.size >= config.maxSolutions) return
                if (System.nanoTime() > totalDeadlineNs || steps >= config.maxBacktrackSteps) {
                    budgetReached = true
                    return
                }
                steps++

                if (rem == 0) {
                    val label = if (current.size <= 3) {
                        "Compact mix (${current.size})"
                    } else {
                        "Balanced mix (${current.size})"
                    }
                    addSolution(current, label)
                    return
                }
                if (idx < 0 || rem < 0) return
                if (!testBit(snapshots[idx], rem)) return

                val v = candidates[idx]
                val canInclude = rem >= v && (rem == v || (idx > 0 && testBit(snapshots[idx - 1], rem - v)))
                val canExclude = idx > 0 && testBit(snapshots[idx - 1], rem)

                if (preferHighBranch) {
                    if (canInclude) {
                        current.add(v)
                        dfs(idx - 1, rem - v, preferHighBranch)
                        current.removeAt(current.lastIndex)
                    }
                    if (!budgetReached && results.size < config.maxSolutions && canExclude) {
                        dfs(idx - 1, rem, preferHighBranch)
                    }
                } else {
                    if (canExclude) {
                        dfs(idx - 1, rem, preferHighBranch)
                    }
                    if (!budgetReached && results.size < config.maxSolutions && canInclude) {
                        current.add(v)
                        dfs(idx - 1, rem - v, preferHighBranch)
                        current.removeAt(current.lastIndex)
                    }
                }
            }

            // Alternate exploration directions to diversify suggestions
            dfs(n - 1, target, preferHighBranch = false)
            if (!budgetReached && results.size < config.maxSolutions) {
                dfs(n - 1, target, preferHighBranch = true)
            }
        }

        val ordered = results.values.sortedWith(
            compareBy<CashMatchOption> { it.count }.thenByDescending { it.numbers.firstOrNull() ?: 0 }
        )

        return if (budgetReached && ordered.size < config.maxSolutions) {
            CashMatcherResult.PartialMatches(
                solutions = ordered,
                budgetReached = true,
            )
        } else {
            CashMatcherResult.ExactMatches(
                solutions = ordered,
                searchExhaustive = !budgetReached,
            )
        }
    }

    private fun reconstructOptimalFewest(
        candidates: List<Int>,
        snapshots: Array<LongArray>,
        minCount: IntArray,
        target: Int,
    ): List<Int>? {
        val result = mutableListOf<Int>()
        var rem = target
        var needed = minCount[target]
        for (i in candidates.lastIndex downTo 0) {
            if (rem == 0) break
            val v = candidates[i]
            val canSkip = i > 0 && testBit(snapshots[i - 1], rem)
            if (v <= rem) {
                val remAfter = rem - v
                val takeValid = if (i == 0) {
                    remAfter == 0
                } else {
                    testBit(snapshots[i - 1], remAfter)
                }
                if (takeValid && minCount[remAfter] + 1 == needed) {
                    result.add(v)
                    rem = remAfter
                    needed--
                    continue
                }
            }
            if (!canSkip && v <= rem && (i == 0 && rem == v)) {
                result.add(v)
                rem = 0
                needed--
            }
        }
        return if (rem == 0) result else null
    }

    private fun reconstructOracleGreedy(
        candidates: List<Int>,
        snapshots: Array<LongArray>,
        target: Int,
        preferHigh: Boolean,
    ): List<Int>? {
        val result = mutableListOf<Int>()
        var rem = target
        for (i in candidates.lastIndex downTo 0) {
            if (rem == 0) break
            val v = candidates[i]
            val canSkip = i > 0 && testBit(snapshots[i - 1], rem)
            val canTake = v <= rem && (rem == v || (i > 0 && testBit(snapshots[i - 1], rem - v)))
            if (preferHigh) {
                if (canTake) {
                    result.add(v)
                    rem -= v
                }
            } else {
                if (!canSkip && canTake) {
                    result.add(v)
                    rem -= v
                }
            }
        }
        return if (rem == 0) result else null
    }

    private fun shiftOrMasked(bits: LongArray, shift: Int, maxBit: Int) {
        if (shift <= 0 || shift > maxBit) return
        val wordShift = shift ushr 6
        val bitShift = shift and 63
        val maxWord = maxBit ushr 6

        if (bitShift == 0) {
            for (w in maxWord downTo wordShift) {
                bits[w] = bits[w] or bits[w - wordShift]
            }
        } else {
            val invShift = 64 - bitShift
            for (w in maxWord downTo wordShift) {
                val srcIdx = w - wordShift
                var shifted = bits[srcIdx] shl bitShift
                if (srcIdx - 1 >= 0) {
                    shifted = shifted or (bits[srcIdx - 1] ushr invShift)
                }
                bits[w] = bits[w] or shifted
            }
        }

        // Mask bits strictly above maxBit in the final word
        val validBitsInLastWord = (maxBit and 63) + 1
        if (validBitsInLastWord < 64) {
            val mask = (1L shl validBitsInLastWord) - 1L
            bits[maxWord] = bits[maxWord] and mask
        }
    }

    private fun testBit(bits: LongArray, index: Int): Boolean {
        if (index < 0) return false
        val word = index ushr 6
        if (word >= bits.size) return false
        return ((bits[word] ushr (index and 63)) and 1L) != 0L
    }

    companion object {
        private const val INF = 1_000_000
    }
}
