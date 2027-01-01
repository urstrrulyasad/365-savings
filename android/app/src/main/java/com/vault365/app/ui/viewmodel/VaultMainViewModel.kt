package com.vault365.app.ui.viewmodel

import com.vault365.app.domain.currency.Iso4217Currency
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.AnalyticsSummary
import com.vault365.app.domain.model.BoardSortOrder
import com.vault365.app.domain.model.CashMatcherResult
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.ChallengeSummary
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.NumberFilterStatus
import com.vault365.app.domain.model.ReminderSettings
import com.vault365.app.domain.model.ReminderStatus
import com.vault365.app.domain.model.SavingsChallenge
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.domain.model.UserPreferences
import com.vault365.app.domain.repository.BackupPreview
import com.vault365.app.domain.repository.BackupRepository
import com.vault365.app.domain.repository.ChallengeRepository
import com.vault365.app.domain.repository.PreferencesRepository
import com.vault365.app.domain.repository.ReminderRepository
import com.vault365.app.domain.usecase.CashMatcherSubsetSumUseCase
import com.vault365.app.domain.usecase.ComputeAnalyticsUseCase
import com.vault365.app.domain.usecase.GenerateChallengeUseCase
import com.vault365.app.domain.usecase.ProcessPaymentUseCase
import com.vault365.app.domain.usecase.UndoPaymentUseCase
import com.vault365.app.worker.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BoardSelectionCoordinator @Inject constructor() {
    private val _selectedNumbers = MutableStateFlow<Set<Int>>(emptySet())
    val selectedNumbers: StateFlow<Set<Int>> = _selectedNumbers.asStateFlow()

    fun toggle(number: Int) {
        _selectedNumbers.update { current ->
            if (number in current) current - number else current + number
        }
    }

    fun setSelection(numbers: Collection<Int>) {
        _selectedNumbers.value = numbers.filter { it in 1..365 }.toSet()
    }

    fun clear() {
        _selectedNumbers.value = emptySet()
    }
}

sealed interface VaultUiEvent {
    data class Message(val text: String) : VaultUiEvent
    data class NavigateToBoard(val openMatcher: Boolean = false) : VaultUiEvent
}

data class VaultAppUiState(
    val isLoading: Boolean = true,
    val activeChallenge: SavingsChallenge? = null,
    val summary: ChallengeSummary? = null,
    val numbers: List<ChallengeNumber> = emptyList(),
    val transactions: List<SavingsTransaction> = emptyList(),
    val analytics: AnalyticsSummary? = null,
    val allChallengeSummaries: List<ChallengeSummary> = emptyList(),
    val selectedNumbers: Set<Int> = emptySet(),
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val reminderStatus: ReminderStatus = ReminderStatus.Paused,
    val userPreferences: UserPreferences = UserPreferences(),
    val sortOrder: BoardSortOrder = BoardSortOrder.ASC,
    val filterStatus: NumberFilterStatus = NumberFilterStatus.ALL,
    val searchQuery: String = "",
    val rangeFilter: IntRange = 1..365,
    val matcherInput: String = "",
    val matcherResult: CashMatcherResult? = null,
    val isMatcherSearching: Boolean = false,
    val isMutating: Boolean = false,
    val pendingBackupJson: String? = null,
    val pendingBackupPreview: BackupPreview? = null,
)

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class VaultMainViewModel @Inject constructor(
    private val challengeRepository: ChallengeRepository,
    private val reminderRepository: ReminderRepository,
    private val preferencesRepository: PreferencesRepository,
    private val backupRepository: BackupRepository,
    private val generateChallengeUseCase: GenerateChallengeUseCase,
    private val processPaymentUseCase: ProcessPaymentUseCase,
    private val undoPaymentUseCase: UndoPaymentUseCase,
    private val cashMatcherUseCase: CashMatcherSubsetSumUseCase,
    private val computeAnalyticsUseCase: ComputeAnalyticsUseCase,
    private val reminderScheduler: ReminderScheduler,
    private val selectionCoordinator: BoardSelectionCoordinator,
) : ViewModel() {

    private val _events = MutableSharedFlow<VaultUiEvent>()
    val events = _events.asSharedFlow()

    private val _filterStatus = MutableStateFlow(NumberFilterStatus.ALL)
    private val _searchQuery = MutableStateFlow("")
    private val _rangeFilter = MutableStateFlow(1..365)
    private val _matcherInput = MutableStateFlow("")
    private val _matcherResult = MutableStateFlow<CashMatcherResult?>(null)
    private val _isMatcherSearching = MutableStateFlow(false)
    private val _isMutating = MutableStateFlow(false)
    private val _pendingBackup = MutableStateFlow<Pair<String, BackupPreview>?>(null)

    private val activeChallengeFlow = challengeRepository.observeActiveChallenge()

    private val activeNumbersFlow = activeChallengeFlow.flatMapLatest { challenge ->
        if (challenge == null) flowOf(emptyList())
        else challengeRepository.observeChallengeNumbers(challenge.id)
    }

    private val activeTransactionsFlow = activeChallengeFlow.flatMapLatest { challenge ->
        if (challenge == null) flowOf(emptyList())
        else challengeRepository.observeChallengeTransactions(challenge.id)
    }

    private val activeSettingsFlow = activeChallengeFlow.flatMapLatest { challenge ->
        if (challenge == null) flowOf(null)
        else challengeRepository.observeChallengeSettings(challenge.id)
    }

    private val dataFlow = combine(
        activeChallengeFlow,
        activeNumbersFlow,
        activeTransactionsFlow,
        challengeRepository.observeAllChallengeSummaries(),
        activeSettingsFlow,
    ) { challenge, numbers, transactions, allSummaries, challengeSettings ->
        DataBundle(challenge, numbers, transactions, allSummaries, challengeSettings?.defaultSort ?: BoardSortOrder.ASC)
    }

    private val uiFiltersFlow = combine(
        selectionCoordinator.selectedNumbers,
        _filterStatus,
        _searchQuery,
        _rangeFilter,
        _isMutating,
    ) { selected, filter, query, range, mutating ->
        FilterBundle(selected, filter, query, range, mutating)
    }

    private val settingsFlow = combine(
        reminderRepository.observeReminderSettings(),
        preferencesRepository.observeUserPreferences(),
        _matcherInput,
        _matcherResult,
        _isMatcherSearching,
    ) { reminder, prefs, matcherIn, matcherRes, matcherBusy ->
        SettingsBundle(reminder, prefs, matcherIn, matcherRes, matcherBusy)
    }

    val uiState: StateFlow<VaultAppUiState> = combine(
        dataFlow,
        uiFiltersFlow,
        settingsFlow,
        _pendingBackup,
    ) { data, filters, settings, pendingBackup ->
        val challenge = data.activeChallenge
        val summary = challenge?.let { ChallengeSummary.fromNumbers(it, data.numbers) }
        val analytics = if (challenge != null) {
            computeAnalyticsUseCase(data.numbers, data.transactions, challenge.createdAtEpochMs)
        } else {
            null
        }
        val reminderStatus = reminderScheduler.evaluateStatus(
            enabled = settings.reminder.enabled,
            hour = settings.reminder.hour,
            minute = settings.reminder.minute,
        )

        // Filter out numbers that became paid concurrently
        val unpaidSet = data.numbers.filterNot { it.isPaid }.map { it.numberValue }.toSet()
        val validSelected = filters.selectedNumbers.intersect(unpaidSet)

        VaultAppUiState(
            isLoading = challenge == null,
            activeChallenge = challenge,
            summary = summary,
            numbers = data.numbers,
            transactions = data.transactions,
            analytics = analytics,
            allChallengeSummaries = data.allSummaries,
            selectedNumbers = validSelected,
            reminderSettings = settings.reminder,
            reminderStatus = reminderStatus,
            userPreferences = settings.prefs,
            sortOrder = data.sortOrder,
            filterStatus = filters.filterStatus,
            searchQuery = filters.searchQuery,
            rangeFilter = filters.rangeFilter,
            matcherInput = settings.matcherInput,
            matcherResult = settings.matcherResult,
            isMatcherSearching = settings.isMatcherSearching,
            isMutating = filters.isMutating,
            pendingBackupJson = pendingBackup?.first,
            pendingBackupPreview = pendingBackup?.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VaultAppUiState(),
    )

    init {
        viewModelScope.launch {
            challengeRepository.ensureInitialChallengeExists()
            reminderScheduler.syncScheduleWithSettings()
        }
    }

    fun toggleNumberSelection(number: Int) {
        val currentNumbers = uiState.value.numbers
        val entry = currentNumbers.firstOrNull { it.numberValue == number } ?: return
        if (entry.isPaid) return
        selectionCoordinator.toggle(number)
    }

    fun clearSelection() {
        selectionCoordinator.clear()
    }

    fun setFilterStatus(status: NumberFilterStatus) {
        _filterStatus.value = status
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setRangeFilter(range: IntRange) {
        _rangeFilter.value = range
    }

    fun toggleSortOrder() {
        val challengeId = uiState.value.activeChallenge?.id ?: return
        val next = if (uiState.value.sortOrder == BoardSortOrder.ASC) BoardSortOrder.DESC else BoardSortOrder.ASC
        viewModelScope.launch {
            challengeRepository.updateChallengeSort(challengeId, next)
        }
    }

    fun confirmSelectedPayment(note: String?) {
        val challengeId = uiState.value.activeChallenge?.id ?: return
        val selected = uiState.value.selectedNumbers.sorted()
        if (selected.isEmpty() || _isMutating.value) return
        confirmNumbersPayment(challengeId, selected, note)
    }

    fun quickPayNumbers(numbers: List<Int>, note: String? = null) {
        val challengeId = uiState.value.activeChallenge?.id ?: return
        if (_isMutating.value) return
        confirmNumbersPayment(challengeId, numbers, note)
    }

    private fun confirmNumbersPayment(challengeId: String, numbers: List<Int>, note: String?) {
        viewModelScope.launch {
            _isMutating.value = true
            try {
                when (val result = processPaymentUseCase(challengeId, numbers, note)) {
                    is DomainResult.Success -> {
                        selectionCoordinator.clear()
                        _matcherResult.value = null
                        val formatted = Iso4217CurrencyCatalog.formatWholeUnits(
                            result.data.totalAmountUnits,
                            result.data.currencyCode,
                        )
                        _events.emit(VaultUiEvent.Message("Saved $formatted (${result.data.numbers.size} number${if (result.data.numbers.size > 1) "s" else ""})"))
                    }
                    is DomainResult.Error -> _events.emit(VaultUiEvent.Message(result.message))
                }
            } finally {
                _isMutating.value = false
            }
        }
    }

    fun reversePayment(
        originalTransactionId: String,
        numbersToReverse: List<Int>,
        reasonNote: String?,
    ) {
        val challengeId = uiState.value.activeChallenge?.id ?: return
        if (_isMutating.value) return
        viewModelScope.launch {
            _isMutating.value = true
            try {
                when (val result = undoPaymentUseCase(challengeId, originalTransactionId, numbersToReverse, reasonNote)) {
                    is DomainResult.Success -> {
                        val formatted = Iso4217CurrencyCatalog.formatWholeUnits(
                            result.data.totalAmountUnits,
                            result.data.currencyCode,
                        )
                        _events.emit(VaultUiEvent.Message("Reversed $formatted and restored ${result.data.numbers.size} number(s) to unpaid."))
                    }
                    is DomainResult.Error -> _events.emit(VaultUiEvent.Message(result.message))
                }
            } finally {
                _isMutating.value = false
            }
        }
    }

    fun updateTransactionNote(transactionId: String, note: String?) {
        viewModelScope.launch {
            when (val res = challengeRepository.updateTransactionNote(transactionId, note)) {
                is DomainResult.Success -> _events.emit(VaultUiEvent.Message("Note updated."))
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun updateMatcherInput(input: String) {
        _matcherInput.value = input.filter { it.isDigit() }.take(6)
    }

    fun runCashMatcher() {
        val amount = _matcherInput.value.toLongOrNull() ?: 0L
        val unpaid = uiState.value.numbers.filterNot { it.isPaid }.map { it.numberValue }
        viewModelScope.launch {
            _isMatcherSearching.value = true
            val result = withContext(Dispatchers.Default) {
                cashMatcherUseCase(requestedAmount = amount, unpaidNumbers = unpaid)
            }
            _matcherResult.value = result
            _isMatcherSearching.value = false
        }
    }

    fun applyMatcherOptionToBoard(numbers: List<Int>) {
        selectionCoordinator.setSelection(numbers)
        _matcherResult.value = null
        viewModelScope.launch {
            _events.emit(VaultUiEvent.NavigateToBoard(openMatcher = false))
        }
    }

    fun dismissMatcherResult() {
        _matcherResult.value = null
    }

    fun createChallenge(title: String, currencyCode: String) {
        viewModelScope.launch {
            when (val res = generateChallengeUseCase(title, currencyCode, makeActive = true)) {
                is DomainResult.Success -> {
                    selectionCoordinator.clear()
                    _events.emit(VaultUiEvent.Message("Created '${res.data.title}' (${res.data.currencyCode})"))
                }
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun switchChallenge(challengeId: String) {
        viewModelScope.launch {
            when (val res = challengeRepository.switchActiveChallenge(challengeId)) {
                is DomainResult.Success -> {
                    selectionCoordinator.clear()
                    _matcherResult.value = null
                }
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun archiveChallenge(challengeId: String) {
        viewModelScope.launch {
            when (val res = challengeRepository.archiveChallenge(challengeId)) {
                is DomainResult.Success -> _events.emit(VaultUiEvent.Message("Challenge archived. All audit records preserved."))
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun reopenChallenge(challengeId: String) {
        viewModelScope.launch {
            when (val res = challengeRepository.reopenChallenge(challengeId)) {
                is DomainResult.Success -> _events.emit(VaultUiEvent.Message("Challenge reopened."))
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun deleteChallengePermanently(challengeId: String, allowAuditedPurge: Boolean) {
        viewModelScope.launch {
            when (val res = challengeRepository.deleteChallengePermanently(challengeId, allowAuditedPurge)) {
                is DomainResult.Success -> {
                    selectionCoordinator.clear()
                    _events.emit(VaultUiEvent.Message("Challenge permanently deleted."))
                }
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun changeChallengeCurrency(newCurrencyCode: String) {
        val challenge = uiState.value.activeChallenge ?: return
        viewModelScope.launch {
            when (val res = challengeRepository.updateChallengeCurrencyBeforeFirstPayment(challenge.id, newCurrencyCode)) {
                is DomainResult.Success -> _events.emit(VaultUiEvent.Message("Challenge currency updated to $newCurrencyCode."))
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun updateReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            reminderRepository.updateReminderSchedule(enabled, hour, minute)
            reminderScheduler.syncScheduleWithSettings()
            _events.emit(VaultUiEvent.Message(if (enabled) "Daily reminder updated." else "Daily reminders paused."))
        }
    }

    fun sendTestNotification() {
        val missingDays = uiState.value.analytics?.missingDaysCount ?: 0
        val sent = reminderScheduler.sendTestNotification(missingDaysCount = missingDays)
        viewModelScope.launch {
            _events.emit(
                VaultUiEvent.Message(
                    if (sent) "Test reminder sent."
                    else "Unable to post notification. Check notification permission and system settings."
                )
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.updateThemeMode(mode)
        }
    }

    suspend fun buildJsonBackup(): DomainResult<String> = backupRepository.exportJsonBackup()

    suspend fun buildActiveCsv(): DomainResult<String> {
        val id = uiState.value.activeChallenge?.id ?: return DomainResult.Error("No active challenge.")
        return backupRepository.exportChallengeCsv(id)
    }

    fun inspectBackupJson(rawJson: String) {
        viewModelScope.launch {
            when (val res = backupRepository.validateJsonBackup(rawJson)) {
                is DomainResult.Success -> _pendingBackup.value = rawJson to res.data
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun cancelPendingRestore() {
        _pendingBackup.value = null
    }

    fun confirmRestoreBackup() {
        val raw = _pendingBackup.value?.first ?: return
        viewModelScope.launch {
            when (val res = backupRepository.restoreJsonBackup(raw, confirmOverwrite = true)) {
                is DomainResult.Success -> {
                    _pendingBackup.value = null
                    selectionCoordinator.clear()
                    reminderScheduler.syncScheduleWithSettings()
                    _events.emit(
                        VaultUiEvent.Message(
                            "Restored ${res.data.challengesRestored} challenge(s) and ${res.data.transactionsRestored} transaction(s)."
                        )
                    )
                }
                is DomainResult.Error -> _events.emit(VaultUiEvent.Message(res.message))
            }
        }
    }

    fun availableCurrencies(): List<Iso4217Currency> = Iso4217CurrencyCatalog.allCurrencies()

    private data class DataBundle(
        val activeChallenge: SavingsChallenge?,
        val numbers: List<ChallengeNumber>,
        val transactions: List<SavingsTransaction>,
        val allSummaries: List<ChallengeSummary>,
        val sortOrder: BoardSortOrder,
    )

    private data class FilterBundle(
        val selectedNumbers: Set<Int>,
        val filterStatus: NumberFilterStatus,
        val searchQuery: String,
        val rangeFilter: IntRange,
        val isMutating: Boolean,
    )

    private data class SettingsBundle(
        val reminder: ReminderSettings,
        val prefs: UserPreferences,
        val matcherInput: String,
        val matcherResult: CashMatcherResult?,
        val isMatcherSearching: Boolean,
    )
}
