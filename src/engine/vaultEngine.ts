import type {
  ChallengeNumber,
  SavingsChallenge,
  SavingsTransaction,
  SavingsTransactionNumber,
  VaultState,
} from '../types/vault';

export const TOTAL_NUMBERS = 365;
export const TOTAL_TARGET_UNITS = 66_795;
export const STORAGE_KEY = 'vault_365_state_v1';

export const POPULAR_CURRENCIES = [
  'INR', 'USD', 'EUR', 'GBP', 'AED', 'SAR', 'JPY',
  'CAD', 'AUD', 'SGD', 'CHF', 'CNY', 'PKR', 'BDT',
];

export interface IsoCurrencyInfo {
  code: string;
  name: string;
  fractionDigits: number;
}

export function getSupportedIsoCurrencies(): IsoCurrencyInfo[] {
  const fallbackCodes = [
    ...POPULAR_CURRENCIES,
    'BRL', 'HKD', 'IDR', 'KRW', 'KWD', 'MYR', 'MXN', 'NGN', 'NOK', 'NZD', 'PHP', 'PLN', 'QAR', 'RUB', 'SEK', 'THB', 'TRY', 'ZAR',
  ];
  const intlWithValues = Intl as unknown as { supportedValuesOf?: (key: string) => string[] };
  const rawCodes = typeof intlWithValues.supportedValuesOf === 'function'
    ? intlWithValues.supportedValuesOf('currency')
    : fallbackCodes;

  const displayNames = typeof Intl.DisplayNames === 'function'
    ? new Intl.DisplayNames(['en'], { type: 'currency' })
    : null;

  const map = new Map<string, IsoCurrencyInfo>();
  for (const code of rawCodes) {
    try {
      const fmt = new Intl.NumberFormat('en', { style: 'currency', currency: code });
      const opts = fmt.resolvedOptions();
      map.set(code, {
        code,
        name: displayNames?.of(code) || code,
        fractionDigits: opts.maximumFractionDigits ?? 2,
      });
    } catch {
      // skip invalid
    }
  }

  const popular = POPULAR_CURRENCIES.map((c) => map.get(c)).filter((x): x is IsoCurrencyInfo => Boolean(x));
  const rest = Array.from(map.values())
    .filter((c) => !POPULAR_CURRENCIES.includes(c.code))
    .sort((a, b) => a.code.localeCompare(b.code));
  return [...popular, ...rest];
}

export function formatCurrencyUnits(amountUnits: number, currencyCode: string, decimals = false): string {
  const locale = currencyCode === 'INR' ? 'en-IN' : 'en-US';
  try {
    const baseOpts = new Intl.NumberFormat(locale, { style: 'currency', currency: currencyCode }).resolvedOptions();
    const frac = decimals ? (baseOpts.maximumFractionDigits ?? 2) : 0;
    return new Intl.NumberFormat(locale, {
      style: 'currency',
      currency: currencyCode,
      minimumFractionDigits: frac,
      maximumFractionDigits: frac,
    }).format(amountUnits);
  } catch {
    return `${currencyCode} ${amountUnits.toLocaleString()}`;
  }
}

export function createInitialChallenge(title: string, currencyCode: string): {
  challenge: SavingsChallenge;
  numbers: ChallengeNumber[];
} {
  const id = crypto.randomUUID ? crypto.randomUUID() : `ch-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  const now = Date.now();
  const challenge: SavingsChallenge = {
    id,
    title: title.trim() || '365 Days Money Saving Challenge',
    currencyCode: currencyCode.toUpperCase(),
    isCurrencyLocked: false,
    status: 'ACTIVE',
    createdAtEpochMs: now,
    archivedAtEpochMs: null,
    completedAtEpochMs: null,
  };
  const numbers: ChallengeNumber[] = Array.from({ length: TOTAL_NUMBERS }, (_, idx) => ({
    id: `${id}:${idx + 1}`,
    challengeId: id,
    numberValue: idx + 1,
    isPaid: false,
    paidAtEpochMs: null,
    currentTransactionId: null,
  }));
  return { challenge, numbers };
}

export function createDefaultState(): VaultState {
  const { challenge, numbers } = createInitialChallenge('365 Days Money Saving Challenge', 'INR');
  return {
    schemaVersion: 1,
    activeChallengeId: challenge.id,
    themeMode: 'LIGHT',
    challenges: [challenge],
    numbers,
    transactions: [],
    transactionNumbers: [],
    reminderSettings: {
      enabled: true,
      hour: 20,
      minute: 0,
      lastNotifiedDateStr: null,
    },
  };
}

export function loadVaultState(): VaultState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return createDefaultState();
    const parsed = JSON.parse(raw) as VaultState;
    if (parsed.schemaVersion !== 1 || !Array.isArray(parsed.challenges) || parsed.challenges.length === 0) {
      return createDefaultState();
    }
    return {
      ...parsed,
      challenges: parsed.challenges.map((c) => {
        if (c.title === '365 Vault Challenge') {
          return { ...c, title: '365 Days Money Saving Challenge' };
        }
        if (c.title.startsWith('365 Vault (')) {
          return { ...c, title: c.title.replace(/^365 Vault \(/, '365 Days Money Saving Challenge (') };
        }
        return c;
      }),
    };
  } catch {
    return createDefaultState();
  }
}

export function saveVaultState(state: VaultState): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
}

export function recordPaymentAtomic(
  state: VaultState,
  challengeId: string,
  selectedNumbers: number[],
  note: string | null,
): { ok: true; state: VaultState; transaction: SavingsTransaction } | { ok: false; error: string } {
  const unique = Array.from(new Set(selectedNumbers)).sort((a, b) => a - b);
  if (unique.length === 0) return { ok: false, error: 'Select at least one unpaid number.' };
  if (unique.some((n) => !Number.isInteger(n) || n < 1 || n > 365)) {
    return { ok: false, error: 'Numbers must be between 1 and 365.' };
  }

  const challenge = state.challenges.find((c) => c.id === challengeId);
  if (!challenge) return { ok: false, error: 'Challenge not found.' };
  if (challenge.status === 'ARCHIVED') {
    return { ok: false, error: 'Archived challenges are read-only.' };
  }

  const chNumbers = state.numbers.filter((n) => n.challengeId === challengeId);
  const byValue = new Map(chNumbers.map((n) => [n.numberValue, n]));
  for (const val of unique) {
    const entry = byValue.get(val);
    if (!entry) return { ok: false, error: `Missing entry #${val}` };
    if (entry.isPaid) return { ok: false, error: `#${val} is already paid. Each number can only be paid once.` };
  }

  const now = Date.now();
  const txId = crypto.randomUUID ? crypto.randomUUID() : `tx-${now}-${Math.random().toString(36).slice(2, 8)}`;
  const totalAmountUnits = unique.reduce((acc, n) => acc + n, 0);

  const newTx: SavingsTransaction = {
    transactionId: txId,
    challengeId,
    type: 'PAYMENT',
    totalAmountUnits,
    currencyCode: challenge.currencyCode,
    timestampEpochMs: now,
    note: note?.trim() || null,
    reversedTransactionId: null,
  };

  const newLinks: SavingsTransactionNumber[] = unique.map((val) => ({
    transactionId: txId,
    challengeNumberId: byValue.get(val)!.id,
    challengeId,
    numberValue: val,
  }));

  const uniqueSet = new Set(unique);
  const updatedNumbers = state.numbers.map((entry) => {
    if (entry.challengeId === challengeId && uniqueSet.has(entry.numberValue)) {
      return { ...entry, isPaid: true, paidAtEpochMs: now, currentTransactionId: txId };
    }
    return entry;
  });

  const paidAfter = updatedNumbers.filter((n) => n.challengeId === challengeId && n.isPaid).length;
  const updatedChallenges = state.challenges.map((c) => {
    if (c.id !== challengeId) return c;
    return {
      ...c,
      isCurrencyLocked: true,
      status: paidAfter >= 365 ? ('COMPLETED' as const) : c.status,
      completedAtEpochMs: paidAfter >= 365 ? now : c.completedAtEpochMs,
    };
  });

  return {
    ok: true,
    transaction: newTx,
    state: {
      ...state,
      challenges: updatedChallenges,
      numbers: updatedNumbers,
      transactions: [newTx, ...state.transactions],
      transactionNumbers: [...state.transactionNumbers, ...newLinks],
    },
  };
}

export function reversePaymentAtomic(
  state: VaultState,
  challengeId: string,
  originalTxId: string,
  numbersToReverse: number[],
  reasonNote: string | null,
): { ok: true; state: VaultState; transaction: SavingsTransaction } | { ok: false; error: string } {
  const unique = Array.from(new Set(numbersToReverse)).sort((a, b) => a - b);
  if (unique.length === 0) return { ok: false, error: 'Select at least one number to reverse.' };

  const challenge = state.challenges.find((c) => c.id === challengeId);
  if (!challenge) return { ok: false, error: 'Challenge not found.' };
  if (challenge.status === 'ARCHIVED') return { ok: false, error: 'Reopen archived challenge before reversing.' };

  const original = state.transactions.find(
    (t) => t.transactionId === originalTxId && t.challengeId === challengeId && t.type === 'PAYMENT',
  );
  if (!original) return { ok: false, error: 'Original payment transaction not found.' };

  const origNumbers = new Set(
    state.transactionNumbers.filter((l) => l.transactionId === originalTxId).map((l) => l.numberValue),
  );
  if (unique.some((v) => !origNumbers.has(v))) {
    return { ok: false, error: 'One or more numbers do not belong to the original payment.' };
  }

  const priorReversalTxIds = new Set(
    state.transactions
      .filter((t) => t.challengeId === challengeId && t.type === 'REVERSAL' && t.reversedTransactionId === originalTxId)
      .map((t) => t.transactionId),
  );
  const alreadyReversed = new Set(
    state.transactionNumbers.filter((l) => priorReversalTxIds.has(l.transactionId)).map((l) => l.numberValue),
  );
  if (unique.some((v) => alreadyReversed.has(v))) {
    return { ok: false, error: 'One or more selected numbers were already reversed.' };
  }

  const chByValue = new Map(
    state.numbers.filter((n) => n.challengeId === challengeId).map((n) => [n.numberValue, n]),
  );
  for (const val of unique) {
    const entry = chByValue.get(val);
    if (!entry || !entry.isPaid || entry.currentTransactionId !== originalTxId) {
      return { ok: false, error: `#${val} is no longer paid against this transaction.` };
    }
  }

  const now = Date.now();
  const revId = crypto.randomUUID ? crypto.randomUUID() : `rev-${now}-${Math.random().toString(36).slice(2, 8)}`;
  const revTotal = unique.reduce((acc, n) => acc + n, 0);

  const revTx: SavingsTransaction = {
    transactionId: revId,
    challengeId,
    type: 'REVERSAL',
    totalAmountUnits: revTotal,
    currencyCode: original.currencyCode,
    timestampEpochMs: now,
    note: reasonNote?.trim() || `Reversal of ${originalTxId.slice(0, 8)}`,
    reversedTransactionId: originalTxId,
  };

  const revLinks: SavingsTransactionNumber[] = unique.map((val) => ({
    transactionId: revId,
    challengeNumberId: chByValue.get(val)!.id,
    challengeId,
    numberValue: val,
  }));

  const uniqueSet = new Set(unique);
  const updatedNumbers = state.numbers.map((entry) => {
    if (entry.challengeId === challengeId && uniqueSet.has(entry.numberValue)) {
      return { ...entry, isPaid: false, paidAtEpochMs: null, currentTransactionId: null };
    }
    return entry;
  });

  const updatedChallenges = state.challenges.map((c) =>
    c.id === challengeId && c.status === 'COMPLETED'
      ? { ...c, status: 'ACTIVE' as const, completedAtEpochMs: null }
      : c,
  );

  return {
    ok: true,
    transaction: revTx,
    state: {
      ...state,
      challenges: updatedChallenges,
      numbers: updatedNumbers,
      transactions: [revTx, ...state.transactions],
      transactionNumbers: [...state.transactionNumbers, ...revLinks],
    },
  };
}

export function computeNextReminderTime(hour: number, minute: number): Date {
  const now = new Date();
  const target = new Date(now);
  target.setHours(hour, minute, 0, 0);
  if (target.getTime() <= now.getTime()) {
    target.setDate(target.getDate() + 1);
  }
  return target;
}

export interface MissingDaysSummary {
  activeSavingDays: number;
  missingDaysCount: number;
  missingDateLabels: string[];
  savedToday: boolean;
  daysSinceStart: number;
  todayKey: string;
}

export function toLocalDateKey(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function computeMissingDays(
  challengeCreatedAtEpochMs: number,
  numbers: ChallengeNumber[],
  now: Date = new Date(),
): MissingDaysSummary {
  const todayLocal = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const todayKey = toLocalDateKey(todayLocal);

  const activeKeys = new Set<string>();
  for (const entry of numbers) {
    if (entry.isPaid && entry.paidAtEpochMs !== null) {
      activeKeys.add(toLocalDateKey(new Date(entry.paidAtEpochMs)));
    }
  }

  const created = new Date(challengeCreatedAtEpochMs);
  const startLocal = new Date(created.getFullYear(), created.getMonth(), created.getDate());
  const effectiveStart = startLocal.getTime() > todayLocal.getTime() ? todayLocal : startLocal;

  const missingDates: Date[] = [];
  const cursor = new Date(effectiveStart);
  while (cursor.getTime() < todayLocal.getTime()) {
    const key = toLocalDateKey(cursor);
    if (!activeKeys.has(key)) {
      missingDates.push(new Date(cursor));
    }
    cursor.setDate(cursor.getDate() + 1);
  }

  const missingDateLabels = missingDates
    .sort((a, b) => b.getTime() - a.getTime())
    .map((d) =>
      d.toLocaleDateString('en-US', {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
      }),
    );

  const daysSinceStart =
    Math.max(0, Math.round((todayLocal.getTime() - effectiveStart.getTime()) / 86_400_000)) + 1;

  return {
    activeSavingDays: activeKeys.size,
    missingDaysCount: missingDates.length,
    missingDateLabels,
    savedToday: activeKeys.has(todayKey),
    daysSinceStart,
    todayKey,
  };
}

