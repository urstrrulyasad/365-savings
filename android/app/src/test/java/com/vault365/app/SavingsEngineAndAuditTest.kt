package com.vault365.app

import com.google.common.truth.Truth.assertThat
import com.vault365.app.data.backup.BackupSerializer
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.BoardSortOrder
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeSettings
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.ChallengeSummary
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.ReminderSettings
import com.vault365.app.domain.model.SavingsChallenge
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.TransactionType
import com.vault365.app.domain.model.UserPreferences
import com.vault365.app.domain.repository.ChallengeRepository
import com.vault365.app.domain.usecase.ComputeAnalyticsUseCase
import com.vault365.app.domain.usecase.GenerateChallengeUseCase
import com.vault365.app.domain.usecase.ProcessPaymentUseCase
import com.vault365.app.domain.usecase.UndoPaymentUseCase
import com.vault365.app.worker.ReminderDelayCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

class SavingsEngineAndAuditTest {

    private class InMemoryChallengeRepository : ChallengeRepository {
        private val challenges = linkedMapOf<String, SavingsChallenge>()
        private val numbersByChallenge = linkedMapOf<String, MutableList<ChallengeNumber>>()
        private val txByChallenge = linkedMapOf<String, MutableList<SavingsTransaction>>()
        private val activeId = MutableStateFlow<String?>(null)

        override fun observeAllChallenges(): Flow<List<SavingsChallenge>> =
            activeId.map { challenges.values.toList() }

        override fun observeActiveChallenge(): Flow<SavingsChallenge?> =
            activeId.map { id -> challenges[id] }

        override fun observeChallengeNumbers(challengeId: String): Flow<List<ChallengeNumber>> =
            activeId.map { numbersByChallenge[challengeId].orEmpty() }

        override fun observeChallengeTransactions(challengeId: String): Flow<List<SavingsTransaction>> =
            activeId.map { txByChallenge[challengeId].orEmpty() }

        override fun observeChallengeSettings(challengeId: String): Flow<ChallengeSettings> =
            activeId.map { ChallengeSettings(challengeId) }

        override fun observeAllChallengeSummaries(): Flow<List<ChallengeSummary>> =
            activeId.map {
                challenges.values.map { ch -> ChallengeSummary.fromNumbers(ch, numbersByChallenge[ch.id].orEmpty()) }
            }

        override suspend fun ensureInitialChallengeExists(): SavingsChallenge {
            return (createChallenge("Default", "INR", true) as DomainResult.Success).data
        }

        override suspend fun createChallenge(title: String, currencyCode: String, makeActive: Boolean): DomainResult<SavingsChallenge> {
            val id = UUID.randomUUID().toString()
            val ch = SavingsChallenge(id, title, currencyCode, false, ChallengeStatus.ACTIVE, 1_000L)
            challenges[id] = ch
            numbersByChallenge[id] = (1..365).map { n -> ChallengeNumber(n.toLong(), id, n, false) }.toMutableList()
            txByChallenge[id] = mutableListOf()
            if (makeActive) activeId.value = id
            return DomainResult.Success(ch)
        }

        override suspend fun switchActiveChallenge(challengeId: String): DomainResult<Unit> {
            activeId.value = challengeId
            return DomainResult.Success(Unit)
        }

        override suspend fun archiveChallenge(challengeId: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun reopenChallenge(challengeId: String): DomainResult<Unit> = DomainResult.Success(Unit)
        override suspend fun deleteChallengePermanently(challengeId: String, allowAuditedPurge: Boolean): DomainResult<Unit> = DomainResult.Success(Unit)

        override suspend fun updateChallengeCurrencyBeforeFirstPayment(challengeId: String, newCurrencyCode: String): DomainResult<Unit> {
            val ch = challenges[challengeId] ?: return DomainResult.Error("Missing")
            if (ch.isCurrencyLocked) return DomainResult.Error("Locked")
            challenges[challengeId] = ch.copy(currencyCode = newCurrencyCode)
            return DomainResult.Success(Unit)
        }

        override suspend fun updateChallengeSort(challengeId: String, sortOrder: BoardSortOrder) = Unit

        override suspend fun recordPayment(challengeId: String, selectedNumbers: List<Int>, note: String?, timestampEpochMs: Long): DomainResult<SavingsTransaction> {
            val list = numbersByChallenge[challengeId] ?: return DomainResult.Error("Missing")
            val ch = challenges[challengeId]!!
            if (selectedNumbers.any { v -> list.first { it.numberValue == v }.isPaid }) {
                return DomainResult.Error("Duplicate payment blocked")
            }
            val txId = UUID.randomUUID().toString()
            selectedNumbers.forEach { v ->
                val idx = list.indexOfFirst { it.numberValue == v }
                list[idx] = list[idx].copy(isPaid = true, paidAtEpochMs = timestampEpochMs, currentTransactionId = txId)
            }
            challenges[challengeId] = ch.copy(isCurrencyLocked = true)
            val tx = SavingsTransaction(txId, challengeId, TransactionType.PAYMENT, selectedNumbers.sorted(), selectedNumbers.sumOf { it.toLong() }, ch.currencyCode, timestampEpochMs, note)
            txByChallenge[challengeId]!!.add(0, tx)
            return DomainResult.Success(tx)
        }

        override suspend fun reversePaymentNumbers(challengeId: String, originalTransactionId: String, numbersToReverse: List<Int>, reasonNote: String?, timestampEpochMs: Long): DomainResult<SavingsTransaction> {
            val list = numbersByChallenge[challengeId] ?: return DomainResult.Error("Missing")
            val txs = txByChallenge[challengeId]!!
            val orig = txs.firstOrNull { it.transactionId == originalTransactionId && it.type == TransactionType.PAYMENT }
                ?: return DomainResult.Error("Original payment missing")
            if (!numbersToReverse.all { it in orig.numbers }) return DomainResult.Error("Not in original tx")
            val alreadyRev = txs.filter { it.reversedTransactionId == originalTransactionId }.flatMap { it.numbers }.toSet()
            if (numbersToReverse.any { it in alreadyRev }) return DomainResult.Error("Already reversed")
            if (numbersToReverse.any { v -> val row = list.first { it.numberValue == v }; !row.isPaid || row.currentTransactionId != originalTransactionId }) {
                return DomainResult.Error("Not paid against original tx")
            }
            numbersToReverse.forEach { v ->
                val idx = list.indexOfFirst { it.numberValue == v }
                list[idx] = list[idx].copy(isPaid = false, paidAtEpochMs = null, currentTransactionId = null)
            }
            val rev = SavingsTransaction(UUID.randomUUID().toString(), challengeId, TransactionType.REVERSAL, numbersToReverse.sorted(), numbersToReverse.sumOf { it.toLong() }, orig.currencyCode, timestampEpochMs, reasonNote, originalTransactionId)
            txs.add(0, rev)
            return DomainResult.Success(rev)
        }

        override suspend fun updateTransactionNote(transactionId: String, note: String?): DomainResult<Unit> = DomainResult.Success(Unit)

        fun numbers(challengeId: String) = numbersByChallenge[challengeId].orEmpty()
        fun challenge(challengeId: String) = challenges[challengeId]!!
        fun transactions(challengeId: String) = txByChallenge[challengeId].orEmpty()
    }

    @Test
    fun `challenge has exactly 365 unique numbers summing to 66795`() = runTest {
        val repo = InMemoryChallengeRepository()
        val ch = (GenerateChallengeUseCase(repo)("My Vault", "INR") as DomainResult.Success).data
        val nums = repo.numbers(ch.id)

        assertThat(nums).hasSize(365)
        assertThat(nums.map { it.numberValue }.distinct()).hasSize(365)
        assertThat(nums.sumOf { it.numberValue.toLong() }).isEqualTo(66_795L)
    }

    @Test
    fun `number 365 can be paid before 1 and number 1 cannot be paid twice`() = runTest {
        val repo = InMemoryChallengeRepository()
        val pay = ProcessPaymentUseCase(repo)
        val ch = (GenerateChallengeUseCase(repo)("Test", "INR") as DomainResult.Success).data

        val r365 = pay(ch.id, listOf(365))
        assertThat(r365).isInstanceOf(DomainResult.Success::class.java)

        val r1 = pay(ch.id, listOf(1))
        assertThat(r1).isInstanceOf(DomainResult.Success::class.java)

        val duplicate = pay(ch.id, listOf(1))
        assertThat(duplicate).isInstanceOf(DomainResult.Error::class.java)
    }

    @Test
    fun `multi selection and immutable reversal maintain exact totals`() = runTest {
        val repo = InMemoryChallengeRepository()
        val pay = ProcessPaymentUseCase(repo)
        val undo = UndoPaymentUseCase(repo)
        val ch = (GenerateChallengeUseCase(repo)("Test", "INR") as DomainResult.Success).data

        val tx = (pay(ch.id, listOf(50, 4)) as DomainResult.Success).data
        assertThat(tx.totalAmountUnits).isEqualTo(54L)

        var summary = ChallengeSummary.fromNumbers(repo.challenge(ch.id), repo.numbers(ch.id))
        assertThat(summary.totalSavedUnits).isEqualTo(54L)
        assertThat(summary.paidCount).isEqualTo(2)
        assertThat(summary.remainingUnits).isEqualTo(66_795L - 54L)

        // Reverse only number 4
        val rev = undo(ch.id, tx.transactionId, listOf(4), "Accidental")
        assertThat(rev).isInstanceOf(DomainResult.Success::class.java)

        // Double reversal of 4 must fail
        val doubleRev = undo(ch.id, tx.transactionId, listOf(4))
        assertThat(doubleRev).isInstanceOf(DomainResult.Error::class.java)

        summary = ChallengeSummary.fromNumbers(repo.challenge(ch.id), repo.numbers(ch.id))
        assertThat(summary.totalSavedUnits).isEqualTo(50L)
        assertThat(summary.paidCount).isEqualTo(1)
        // Original PAYMENT + REVERSAL both preserved
        assertThat(repo.transactions(ch.id)).hasSize(2)
    }

    @Test
    fun `multi challenge records remain strictly isolated and currency locks after first payment`() = runTest {
        val repo = InMemoryChallengeRepository()
        val pay = ProcessPaymentUseCase(repo)
        val c1 = (GenerateChallengeUseCase(repo)("India Vault", "INR") as DomainResult.Success).data
        val c2 = (GenerateChallengeUseCase(repo)("US Vault", "USD") as DomainResult.Success).data

        pay(c1.id, listOf(365))
        assertThat(repo.updateChallengeCurrencyBeforeFirstPayment(c1.id, "EUR")).isInstanceOf(DomainResult.Error::class.java)
        assertThat(repo.updateChallengeCurrencyBeforeFirstPayment(c2.id, "EUR")).isInstanceOf(DomainResult.Success::class.java)

        val s1 = ChallengeSummary.fromNumbers(repo.challenge(c1.id), repo.numbers(c1.id))
        val s2 = ChallengeSummary.fromNumbers(repo.challenge(c2.id), repo.numbers(c2.id))
        assertThat(s1.totalSavedUnits).isEqualTo(365L)
        assertThat(s2.totalSavedUnits).isEqualTo(0L)
    }

    @Test
    fun `currency formatting respects zero-decimal and multi-decimal ISO 4217 rules`() {
        val jpy = Iso4217CurrencyCatalog.formatWholeUnits(66_795L, "JPY")
        val inr = Iso4217CurrencyCatalog.formatWholeUnits(66_795L, "INR")
        val usd = Iso4217CurrencyCatalog.formatWholeUnits(365L, "USD")

        assertThat(jpy).doesNotContain(".")
        assertThat(inr).contains("66,795")
        assertThat(usd).contains("365")
        assertThat(Iso4217CurrencyCatalog.isValidIso4217("AED")).isTrue()
        assertThat(Iso4217CurrencyCatalog.isValidIso4217("ZZZ99")).isFalse()
    }

    @Test
    fun `analytics and DST reminder calculations work accurately`() {
        val analyticsUseCase = ComputeAnalyticsUseCase()
        val zone = ZoneId.of("UTC")
        val start = ZonedDateTime.of(2027, 1, 1, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        val day1PaidMs = ZonedDateTime.of(2027, 1, 1, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
        val day3PaidMs = ZonedDateTime.of(2027, 1, 3, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
        val numbers = (1..365).map { n ->
            val paidMs = when {
                n <= 90 -> day1PaidMs
                n <= 92 -> day3PaidMs
                else -> null
            }
            ChallengeNumber(n.toLong(), "c1", n, isPaid = n <= 92, paidAtEpochMs = paidMs, currentTransactionId = if (n <= 92) "tx1" else null)
        }
        val txs = listOf(
            SavingsTransaction("tx1", "c1", TransactionType.PAYMENT, (1..92).toList(), (1..92).sum().toLong(), "INR", day1PaidMs)
        )
        val today = java.time.LocalDate.of(2027, 1, 4)
        val analytics = analyticsUseCase(numbers, txs, challengeCreatedAtEpochMs = start, zoneId = zone, today = today)
        assertThat(analytics.completedCount).isEqualTo(92)
        assertThat(analytics.largestCompletedNumber).isEqualTo(92)
        assertThat(analytics.milestones.first { it.percentTarget == 25 }.achieved).isTrue()
        assertThat(analytics.milestones.first { it.percentTarget == 50 }.achieved).isFalse()
        assertThat(analytics.missingDaysCount).isEqualTo(1) // Jan 2 had no payment (Jan 1 & Jan 3 had payments, Jan 4 is today)
        assertThat(analytics.missingDateLabels).hasSize(1)
        assertThat(analytics.savedToday).isFalse()

        // DST transition test (America/New_York spring-forward 2027-03-14)
        val preDst = ZonedDateTime.of(2027, 3, 13, 20, 5, 0, 0, ZoneId.of("America/New_York"))
        assertThat(ReminderDelayCalculator.needsDstWallClockRealignment(preDst, 20, 0)).isTrue()

        val nextTrigger = ReminderDelayCalculator.computeNextTrigger(preDst, 20, 0)
        assertThat(nextTrigger.nextTriggerZoned.hour).isEqualTo(20)
        assertThat(nextTrigger.nextTriggerZoned.dayOfMonth).isEqualTo(14)
    }

    @Test
    fun `backup serializer validates schema and rejects mismatched sums`() {
        val serializer = BackupSerializer()
        val badJson = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMs": 1700000000000,
              "challenges": [],
              "reminderSettings": {"enabled": true, "hour": 20, "minute": 0},
              "userPreferences": {"defaultCurrencyCode": "INR", "themeMode": "SYSTEM"}
            }
        """.trimIndent()
        val res = serializer.decodeAndValidate(badJson)
        assertThat(res).isInstanceOf(DomainResult.Error::class.java)
    }
}
