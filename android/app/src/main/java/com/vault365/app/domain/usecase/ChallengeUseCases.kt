package com.vault365.app.domain.usecase

import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.SavingsChallenge
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.repository.ChallengeRepository
import javax.inject.Inject

class GenerateChallengeUseCase @Inject constructor(
    private val repository: ChallengeRepository,
) {
    suspend operator fun invoke(
        title: String,
        currencyCode: String,
        makeActive: Boolean = true,
    ): DomainResult<SavingsChallenge> {
        val cleanTitle = title.trim().ifBlank { "365 Savings Vault" }
        val normalizedCurrency = currencyCode.trim().uppercase()
        if (!Iso4217CurrencyCatalog.isValidIso4217(normalizedCurrency)) {
            return DomainResult.Error("Unsupported ISO 4217 currency code: $currencyCode")
        }
        return repository.createChallenge(cleanTitle, normalizedCurrency, makeActive)
    }
}

class ProcessPaymentUseCase @Inject constructor(
    private val repository: ChallengeRepository,
) {
    suspend operator fun invoke(
        challengeId: String,
        selectedNumbers: List<Int>,
        note: String? = null,
    ): DomainResult<SavingsTransaction> {
        val distinct = selectedNumbers.distinct().sorted()
        if (distinct.isEmpty()) {
            return DomainResult.Error("Select at least one unpaid number to record a payment.")
        }
        if (distinct.any { it !in 1..365 }) {
            return DomainResult.Error("All numbers must be between 1 and 365.")
        }
        return repository.recordPayment(
            challengeId = challengeId,
            selectedNumbers = distinct,
            note = note?.trim()?.ifBlank { null },
        )
    }
}

class UndoPaymentUseCase @Inject constructor(
    private val repository: ChallengeRepository,
) {
    suspend operator fun invoke(
        challengeId: String,
        originalTransactionId: String,
        numbersToReverse: List<Int>,
        reasonNote: String? = null,
    ): DomainResult<SavingsTransaction> {
        val distinct = numbersToReverse.distinct().sorted()
        if (distinct.isEmpty()) {
            return DomainResult.Error("Select at least one paid number to reverse.")
        }
        return repository.reversePaymentNumbers(
            challengeId = challengeId,
            originalTransactionId = originalTransactionId,
            numbersToReverse = distinct,
            reasonNote = reasonNote?.trim()?.ifBlank { null },
        )
    }
}
