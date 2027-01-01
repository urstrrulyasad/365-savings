package com.vault365.app.data.backup

import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.domain.model.TransactionType
import com.vault365.app.domain.repository.BackupPreview
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupSerializer @Inject constructor() {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = false
        encodeDefaults = true
    }

    fun encode(payload: VaultBackupPayload): String = json.encodeToString(payload)

    fun decodeAndValidate(rawJson: String): DomainResult<Pair<VaultBackupPayload, BackupPreview>> {
        val payload = runCatching { json.decodeFromString<VaultBackupPayload>(rawJson) }
            .getOrElse { ex ->
                return DomainResult.Error("Invalid backup JSON format: ${ex.message ?: "unable to parse"}")
            }

        if (payload.schemaVersion != CURRENT_SCHEMA_VERSION) {
            return DomainResult.Error("Unsupported backup schema version: ${payload.schemaVersion}. Expected $CURRENT_SCHEMA_VERSION.")
        }
        if (payload.challenges.isEmpty()) {
            return DomainResult.Error("Backup contains no savings challenges.")
        }
        if (!Iso4217CurrencyCatalog.isValidIso4217(payload.userPreferences.defaultCurrencyCode)) {
            return DomainResult.Error("Invalid default currency in backup preferences.")
        }
        if (payload.reminderSettings.hour !in 0..23 || payload.reminderSettings.minute !in 0..59) {
            return DomainResult.Error("Invalid reminder time in backup.")
        }
        if (runCatching { ThemeMode.valueOf(payload.userPreferences.themeMode) }.isFailure) {
            return DomainResult.Error("Invalid theme mode in backup.")
        }

        val challengeIds = HashSet<String>()
        val globalTransactionIds = HashSet<String>()
        var totalPaidCount = 0
        var totalTransactions = 0

        for (challenge in payload.challenges) {
            if (challenge.id.isBlank() || !challengeIds.add(challenge.id)) {
                return DomainResult.Error("Duplicate or blank challenge ID found in backup: ${challenge.id}")
            }
            if (!Iso4217CurrencyCatalog.isValidIso4217(challenge.currencyCode)) {
                return DomainResult.Error("Unsupported ISO 4217 currency in challenge '${challenge.title}': ${challenge.currencyCode}")
            }
            if (runCatching { ChallengeStatus.valueOf(challenge.status) }.isFailure) {
                return DomainResult.Error("Invalid challenge status in '${challenge.title}'.")
            }

            if (challenge.numbers.size != 365) {
                return DomainResult.Error("Challenge '${challenge.title}' must have exactly 365 entries (found ${challenge.numbers.size}).")
            }
            val seenNumbers = HashSet<Int>()
            for (entry in challenge.numbers) {
                if (entry.numberValue !in 1..365 || !seenNumbers.add(entry.numberValue)) {
                    return DomainResult.Error("Invalid or duplicate number ${entry.numberValue} in challenge '${challenge.title}'.")
                }
                if (entry.isPaid) {
                    if (entry.paidAtEpochMs == null || entry.currentTransactionId.isNullOrBlank()) {
                        return DomainResult.Error("Paid number ${entry.numberValue} is missing its payment timestamp or transaction link.")
                    }
                    totalPaidCount++
                }
            }

            val txById = HashMap<String, BackupTransaction>()
            for (tx in challenge.transactions) {
                if (tx.transactionId.isBlank() || !globalTransactionIds.add(tx.transactionId)) {
                    return DomainResult.Error("Duplicate or blank transaction ID found in backup: ${tx.transactionId}")
                }
                val type = runCatching { TransactionType.valueOf(tx.type) }
                    .getOrElse { return DomainResult.Error("Invalid transaction type '${tx.type}'.") }
                if (tx.numbers.isEmpty() || tx.numbers.distinct().size != tx.numbers.size || tx.numbers.any { it !in 1..365 }) {
                    return DomainResult.Error("Transaction ${tx.transactionId} contains invalid or duplicate numbers.")
                }
                val expectedSum = tx.numbers.sumOf { it.toLong() }
                if (tx.totalAmountUnits != expectedSum) {
                    return DomainResult.Error("Transaction ${tx.transactionId} total (${tx.totalAmountUnits}) does not match selected numbers sum ($expectedSum).")
                }
                if (type == TransactionType.REVERSAL && tx.reversedTransactionId.isNullOrBlank()) {
                    return DomainResult.Error("Reversal transaction ${tx.transactionId} is missing its reversedTransactionId.")
                }
                txById[tx.transactionId] = tx
                totalTransactions++
            }

            // Cross-check payment references
            for (tx in challenge.transactions) {
                if (tx.type == TransactionType.REVERSAL.name) {
                    val orig = txById[tx.reversedTransactionId]
                        ?: return DomainResult.Error("Reversal ${tx.transactionId} references missing original transaction ${tx.reversedTransactionId}.")
                    if (orig.type != TransactionType.PAYMENT.name) {
                        return DomainResult.Error("Reversal ${tx.transactionId} does not point to a PAYMENT transaction.")
                    }
                }
            }
            for (entry in challenge.numbers.filter { it.isPaid }) {
                val linked = txById[entry.currentTransactionId]
                    ?: return DomainResult.Error("Paid number ${entry.numberValue} points to missing transaction ${entry.currentTransactionId}.")
                if (linked.type != TransactionType.PAYMENT.name || entry.numberValue !in linked.numbers) {
                    return DomainResult.Error("Paid number ${entry.numberValue} does not match linked transaction ${linked.transactionId}.")
                }
            }
        }

        val preview = BackupPreview(
            schemaVersion = payload.schemaVersion,
            exportedAtEpochMs = payload.exportedAtEpochMs,
            challengeCount = payload.challenges.size,
            totalPaidNumbers = totalPaidCount,
            totalTransactions = totalTransactions,
        )
        return DomainResult.Success(payload to preview)
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object CsvExporter {
    private val isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun exportTransactionsCsv(
        challengeTitle: String,
        transactions: List<SavingsTransaction>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val sb = StringBuilder()
        sb.appendLine("TransactionID,Challenge,Type,TimestampISO,Currency,Numbers,TotalAmount,ReversedTransactionID,Note")
        transactions.sortedByDescending { it.timestampEpochMs }.forEach { tx ->
            val timestampIso = Instant.ofEpochMilli(tx.timestampEpochMs).atZone(zoneId).format(isoFormatter)
            val nums = tx.numbers.joinToString(" ")
            val note = tx.note.orEmpty()
            val revId = tx.reversedTransactionId.orEmpty()
            sb.appendLine(
                listOf(
                    escapeCsv(tx.transactionId),
                    escapeCsv(challengeTitle),
                    escapeCsv(tx.type.name),
                    escapeCsv(timestampIso),
                    escapeCsv(tx.currencyCode),
                    escapeCsv(nums),
                    tx.totalAmountUnits.toString(),
                    escapeCsv(revId),
                    escapeCsv(note),
                ).joinToString(",")
            )
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
