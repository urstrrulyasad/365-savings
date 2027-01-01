import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  Archive,
  BarChart3,
  Bell,
  BellOff,
  Check,
  CheckCircle2,
  DollarSign,
  Download,
  Edit3,
  Grid3X3,
  History,
  Home,
  Lock,
  Moon,
  Plus,
  Search,
  Settings,
  Sparkles,
  Sun,
  Trash2,
  Undo2,
  Upload,
  X,
} from 'lucide-react';
import { solveCashMatcher } from './engine/cashMatcher';
import {
  TOTAL_NUMBERS,
  TOTAL_TARGET_UNITS,
  computeMissingDays,
  computeNextReminderTime,
  createInitialChallenge,
  formatCurrencyUnits,
  getSupportedIsoCurrencies,
  loadVaultState,
  recordPaymentAtomic,
  reversePaymentAtomic,
  saveVaultState,
} from './engine/vaultEngine';
import type {
  CashMatcherResult,
  ChallengeNumber,
  SavingsTransaction,
  ThemeMode,
  VaultState,
} from './types/vault';

type TabKey = 'home' | 'board' | 'analytics' | 'history' | 'settings';
type BoardFilter = 'ALL' | 'UNPAID' | 'PAID';

const BOARD_RANGES: Array<{ label: string; min: number; max: number }> = [
  { label: 'All', min: 1, max: 365 },
  { label: '1–100', min: 1, max: 100 },
  { label: '101–200', min: 101, max: 200 },
  { label: '201–300', min: 201, max: 300 },
  { label: '301–365', min: 301, max: 365 },
];

export default function App() {
  const [state, setState] = useState<VaultState>(() => loadVaultState());
  const [activeTab, setActiveTab] = useState<TabKey>('home');
  const [selectedNumbers, setSelectedNumbers] = useState<number[]>([]);
  const [paymentNote, setPaymentNote] = useState('');
  const [boardFilter, setBoardFilter] = useState<BoardFilter>('ALL');
  const [boardSearch, setBoardSearch] = useState('');
  const [boardRange, setBoardRange] = useState<{ min: number; max: number }>({ min: 1, max: 365 });
  const [sortDesc, setSortDesc] = useState(false);
  const [quickInput, setQuickInput] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [autoReminderBanner, setAutoReminderBanner] = useState<string | null>(null);

  // Modals
  const [showMatcherModal, setShowMatcherModal] = useState(false);
  const [matcherInput, setMatcherInput] = useState('');
  const [matcherResult, setMatcherResult] = useState<CashMatcherResult | null>(null);
  const [showChallengesModal, setShowChallengesModal] = useState(false);
  const [showCurrencyModal, setShowCurrencyModal] = useState(false);
  const [currencyMode, setCurrencyMode] = useState<'change' | 'newChallenge'>('change');
  const [currencySearch, setCurrencySearch] = useState('');
  const [inspectedPaid, setInspectedPaid] = useState<ChallengeNumber | null>(null);
  const [pendingReversal, setPendingReversal] = useState<{
    originalTxId: string;
    numbers: number[];
    paidAt: number | null;
  } | null>(null);
  const [reversalReason, setReversalReason] = useState('');
  const [editingTx, setEditingTx] = useState<SavingsTransaction | null>(null);
  const [editNoteDraft, setEditNoteDraft] = useState('');
  const [newChallengeTitle, setNewChallengeTitle] = useState('');
  const [newChallengeCurrency, setNewChallengeCurrency] = useState('INR');
  const [pendingDeleteChallengeId, setPendingDeleteChallengeId] = useState<string | null>(null);
  const [pendingRestoreRaw, setPendingRestoreRaw] = useState<{
    raw: string;
    challengeCount: number;
    paidCount: number;
    txCount: number;
  } | null>(null);

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const currencies = useMemo(() => getSupportedIsoCurrencies(), []);

  useEffect(() => {
    saveVaultState(state);
  }, [state]);

  useEffect(() => {
    const isDark =
      state.themeMode === 'DARK' ||
      (state.themeMode === 'SYSTEM' && window.matchMedia?.('(prefers-color-scheme: dark)').matches);
    document.documentElement.classList.toggle('dark', isDark);
  }, [state.themeMode]);

  useEffect(() => {
    if (!toast) return;
    const t = window.setTimeout(() => setToast(null), 3200);
    return () => window.clearTimeout(t);
  }, [toast]);

  const activeChallenge = useMemo(
    () => state.challenges.find((c) => c.id === state.activeChallengeId) ?? state.challenges[0],
    [state.challenges, state.activeChallengeId],
  );

  const challengeNumbers = useMemo(
    () =>
      state.numbers
        .filter((n) => n.challengeId === activeChallenge.id)
        .sort((a, b) => a.numberValue - b.numberValue),
    [state.numbers, activeChallenge.id],
  );

  const challengeTransactions = useMemo(
    () =>
      state.transactions
        .filter((t) => t.challengeId === activeChallenge.id)
        .sort((a, b) => b.timestampEpochMs - a.timestampEpochMs),
    [state.transactions, activeChallenge.id],
  );

  const txNumbersMap = useMemo(() => {
    const map = new Map<string, number[]>();
    for (const link of state.transactionNumbers) {
      if (link.challengeId !== activeChallenge.id) continue;
      const arr = map.get(link.transactionId) ?? [];
      arr.push(link.numberValue);
      map.set(link.transactionId, arr);
    }
    for (const [k, v] of map.entries()) {
      map.set(k, v.sort((a, b) => a - b));
    }
    return map;
  }, [state.transactionNumbers, activeChallenge.id]);

  const reversedByOriginalMap = useMemo(() => {
    const map = new Map<string, Set<number>>();
    for (const tx of challengeTransactions) {
      if (tx.type === 'REVERSAL' && tx.reversedTransactionId) {
        const set = map.get(tx.reversedTransactionId) ?? new Set<number>();
        for (const num of txNumbersMap.get(tx.transactionId) ?? []) {
          set.add(num);
        }
        map.set(tx.reversedTransactionId, set);
      }
    }
    return map;
  }, [challengeTransactions, txNumbersMap]);

  const metrics = useMemo(() => {
    const paid = challengeNumbers.filter((n) => n.isPaid);
    const unpaid = challengeNumbers.filter((n) => !n.isPaid);
    const totalSaved = paid.reduce((acc, n) => acc + n.numberValue, 0);
    const remainingTarget = TOTAL_TARGET_UNITS - totalSaved;
    const paidCount = paid.length;
    const remainingCount = TOTAL_NUMBERS - paidCount;
    const completionPercent = (paidCount / TOTAL_NUMBERS) * 100;
    return { paid, unpaid, totalSaved, remainingTarget, paidCount, remainingCount, completionPercent };
  }, [challengeNumbers]);

  const missingDaysInfo = useMemo(
    () => computeMissingDays(activeChallenge.createdAtEpochMs, challengeNumbers),
    [activeChallenge.createdAtEpochMs, challengeNumbers],
  );

  const buildAmountFreeReminderMessage = (missingCount: number) =>
    missingCount > 0
      ? `Daily reminder: Your 365 Days Money Saving Challenge is waiting! You have ${missingCount} missed day(s) — pick any unpaid number today to keep growing your savings.`
      : 'Daily reminder: Your 365 Days Money Saving Challenge is waiting! Take a moment today to pick any unpaid number and keep your savings streak alive.';

  useEffect(() => {
    const checkAutoDailyReminder = () => {
      const { enabled, hour, minute, lastNotifiedDateStr } = state.reminderSettings;
      if (!enabled || metrics.remainingCount === 0 || missingDaysInfo.savedToday) return;
      if (lastNotifiedDateStr === missingDaysInfo.todayKey) return;

      const now = new Date();
      const scheduled = new Date(now);
      scheduled.setHours(hour, minute, 0, 0);
      if (now.getTime() < scheduled.getTime()) return;

      const message = buildAmountFreeReminderMessage(missingDaysInfo.missingDaysCount);
      setAutoReminderBanner(message);
      setState((s) => ({
        ...s,
        reminderSettings: { ...s.reminderSettings, lastNotifiedDateStr: missingDaysInfo.todayKey },
      }));
      if (typeof Notification !== 'undefined' && Notification.permission === 'granted') {
        try {
          new Notification('365 Days Money Saving Challenge', { body: message });
        } catch {
          // Ignore browser notification restrictions inside iframe
        }
      }
    };

    checkAutoDailyReminder();
    const timer = window.setInterval(checkAutoDailyReminder, 30_000);
    return () => window.clearInterval(timer);
  }, [
    state.reminderSettings,
    metrics.remainingCount,
    missingDaysInfo.savedToday,
    missingDaysInfo.todayKey,
    missingDaysInfo.missingDaysCount,
  ]);

  const quickSuggestions = useMemo(() => {
    const u = metrics.unpaid.map((n) => n.numberValue);
    if (u.length === 0) return [];
    const picks = [
      u[0],
      u.find((v) => v >= 10),
      u.find((v) => v >= 50),
      u.find((v) => v >= 100),
      u[u.length - 1],
    ].filter((v): v is number => v !== undefined);
    return Array.from(new Set(picks)).slice(0, 5);
  }, [metrics.unpaid]);

  const analytics = useMemo(() => {
    const paid = metrics.paid;
    const paymentTxs = challengeTransactions.filter((t) => t.type === 'PAYMENT');
    const reversalTxs = challengeTransactions.filter((t) => t.type === 'REVERSAL');
    const avgTx =
      paymentTxs.length > 0
        ? paymentTxs.reduce((acc, t) => acc + t.totalAmountUnits, 0) / paymentTxs.length
        : 0;
    const largest = paid.length > 0 ? Math.max(...paid.map((n) => n.numberValue)) : null;

    const monthly = new Map<string, { amount: number; count: number }>();
    const daily = new Map<string, { amount: number; count: number }>();
    const uniqueDays = new Set<string>();

    for (const item of paid) {
      if (!item.paidAtEpochMs) continue;
      const d = new Date(item.paidAtEpochMs);
      const monthKey = d.toLocaleDateString('en-US', { month: 'short', year: 'numeric' });
      const dayKey = d.toLocaleDateString('en-US', { day: '2-digit', month: 'short' });
      uniqueDays.add(d.toISOString().slice(0, 10));
      const m = monthly.get(monthKey) ?? { amount: 0, count: 0 };
      m.amount += item.numberValue;
      m.count += 1;
      monthly.set(monthKey, m);

      const dy = daily.get(dayKey) ?? { amount: 0, count: 0 };
      dy.amount += item.numberValue;
      dy.count += 1;
      daily.set(dayKey, dy);
    }

    const milestones = [25, 50, 75, 100].map((pct) => {
      const req = Math.ceil((TOTAL_NUMBERS * pct) / 100);
      return { pct, req, achieved: metrics.paidCount >= req };
    });

    return {
      avgTx,
      largest,
      paymentCount: paymentTxs.length,
      reversalCount: reversalTxs.length,
      activeDays: uniqueDays.size,
      monthly: Array.from(monthly.entries()),
      daily: Array.from(daily.entries()).slice(0, 10),
      milestones,
    };
  }, [metrics, challengeTransactions]);

  const visibleBoardNumbers = useMemo(() => {
    const q = boardSearch.trim();
    return challengeNumbers
      .filter((n) => n.numberValue >= boardRange.min && n.numberValue <= boardRange.max)
      .filter((n) => (boardFilter === 'ALL' ? true : boardFilter === 'PAID' ? n.isPaid : !n.isPaid))
      .filter((n) => (q === '' ? true : n.numberValue.toString().includes(q)))
      .sort((a, b) => (sortDesc ? b.numberValue - a.numberValue : a.numberValue - b.numberValue));
  }, [challengeNumbers, boardRange, boardFilter, boardSearch, sortDesc]);

  const handlePayNumbers = (nums: number[], note: string | null) => {
    const res = recordPaymentAtomic(state, activeChallenge.id, nums, note);
    if (!res.ok) {
      setToast(res.error);
      return;
    }
    setState(res.state);
    setSelectedNumbers([]);
    setPaymentNote('');
    setQuickInput('');
    setAutoReminderBanner(null);
    setToast(
      `Saved ${formatCurrencyUnits(res.transaction.totalAmountUnits, activeChallenge.currencyCode)} (${nums.length} number${nums.length > 1 ? 's' : ''})`,
    );
  };

  const handleConfirmReversal = () => {
    if (!pendingReversal) return;
    const res = reversePaymentAtomic(
      state,
      activeChallenge.id,
      pendingReversal.originalTxId,
      pendingReversal.numbers,
      reversalReason || null,
    );
    if (!res.ok) {
      setToast(res.error);
      return;
    }
    setState(res.state);
    setPendingReversal(null);
    setReversalReason('');
    setToast(
      `Reversed ${formatCurrencyUnits(res.transaction.totalAmountUnits, activeChallenge.currencyCode)} back to unpaid.`,
    );
  };

  const handleRunMatcher = () => {
    const amount = Number.parseInt(matcherInput, 10);
    const unpaid = metrics.unpaid.map((n) => n.numberValue);
    setMatcherResult(solveCashMatcher(amount, unpaid));
  };

  const handleExportJson = () => {
    const blob = new Blob([JSON.stringify(state, null, 2)], { type: 'application/json' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = '365-vault-backup.json';
    a.click();
    URL.revokeObjectURL(url);
    setToast('JSON backup downloaded.');
  };

  const handleExportCsv = () => {
    const rows = [
      'TransactionID,Challenge,Type,TimestampISO,Currency,Numbers,TotalAmount,ReversedTransactionID,Note',
      ...challengeTransactions.map((tx) => {
        const nums = (txNumbersMap.get(tx.transactionId) ?? []).join(' ');
        const esc = (v: string) => `"${v.replace(/"/g, '""')}"`;
        return [
          esc(tx.transactionId),
          esc(activeChallenge.title),
          esc(tx.type),
          esc(new Date(tx.timestampEpochMs).toISOString()),
          esc(tx.currencyCode),
          esc(nums),
          tx.totalAmountUnits,
          esc(tx.reversedTransactionId ?? ''),
          esc(tx.note ?? ''),
        ].join(',');
      }),
    ];
    const blob = new Blob([rows.join('\n')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = '365-vault-ledger.csv';
    a.click();
    URL.revokeObjectURL(url);
    setToast('CSV ledger downloaded.');
  };

  const handleFileImport = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      try {
        const raw = String(reader.result ?? '');
        const parsed = JSON.parse(raw) as VaultState;
        if (parsed.schemaVersion !== 1 || !Array.isArray(parsed.challenges) || parsed.challenges.length === 0) {
          setToast('Invalid backup schema or empty challenge list.');
          return;
        }
        const paidCount = parsed.numbers.filter((n) => n.isPaid).length;
        setPendingRestoreRaw({
          raw,
          challengeCount: parsed.challenges.length,
          paidCount,
          txCount: parsed.transactions.length,
        });
      } catch {
        setToast('Unable to parse backup JSON.');
      }
    };
    reader.readAsText(file);
  };

  const nextReminderDate = computeNextReminderTime(state.reminderSettings.hour, state.reminderSettings.minute);
  const selectedSum = selectedNumbers.reduce((acc, n) => acc + n, 0);
  const typedQuick = Number.parseInt(quickInput, 10);
  const typedQuickValid =
    Number.isInteger(typedQuick) &&
    typedQuick >= 1 &&
    typedQuick <= 365 &&
    metrics.unpaid.some((n) => n.numberValue === typedQuick);

  return (
    <div className="min-h-screen bg-slate-50 text-slate-900 dark:bg-slate-950 dark:text-slate-100 pb-20 lg:pb-8">
      {/* Top Bar Contract (3 zones) */}
      <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur-md dark:border-slate-800 dark:bg-slate-900/95">
        <div className="mx-auto flex h-14 max-w-6xl items-center justify-between gap-8 px-4 sm:px-6">
          <button
            type="button"
            onClick={() => setActiveTab('home')}
            className="inline-flex items-center gap-2 font-display text-sm sm:text-base font-bold tracking-tight text-slate-900 dark:text-white whitespace-nowrap shrink-0"
          >
            <span className="grid h-7 w-7 place-items-center rounded-lg bg-emerald-600 text-white shrink-0">
              <DollarSign className="h-4 w-4" />
            </span>
            <span className="truncate max-w-[185px] sm:max-w-none">365 Days Money Saving Challenge</span>
          </button>

          <nav className="hidden lg:flex items-center gap-6 text-sm font-medium text-slate-600 dark:text-slate-300">
            {(
              [
                ['home', 'Home'],
                ['board', 'Number Board'],
                ['analytics', 'Analytics'],
                ['history', 'History'],
                ['settings', 'Settings'],
              ] as Array<[TabKey, string]>
            ).map(([key, label]) => (
              <button
                key={key}
                type="button"
                onClick={() => setActiveTab(key)}
                className={`py-2 whitespace-nowrap shrink-0 transition-colors ${
                  activeTab === key
                    ? 'text-emerald-700 dark:text-emerald-400 font-semibold border-b-2 border-emerald-600'
                    : 'hover:text-slate-900 dark:hover:text-white'
                }`}
              >
                {label}
              </button>
            ))}
          </nav>

          <button
            type="button"
            onClick={() => {
              setMatcherResult(null);
              setShowMatcherModal(true);
            }}
            className="inline-flex min-h-[40px] items-center gap-2 rounded-lg bg-emerald-600 px-4 py-2 text-xs font-semibold text-white hover:bg-emerald-700 transition-colors whitespace-nowrap shrink-0"
          >
            <Sparkles className="h-4 w-4" />
            Cash Matcher
          </button>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-4 py-5 sm:px-6">
        {autoReminderBanner && (
          <div className="mb-4 flex items-start justify-between gap-3 rounded-2xl border border-emerald-300 bg-emerald-50 px-4 py-3 text-sm text-emerald-950 dark:border-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-100">
            <div className="flex items-start gap-2.5">
              <Bell className="mt-0.5 h-4 w-4 text-emerald-600 dark:text-emerald-400 shrink-0" />
              <div>
                <p className="font-semibold">Daily Savings Reminder</p>
                <p className="text-xs text-emerald-900/90 dark:text-emerald-200/90">{autoReminderBanner}</p>
              </div>
            </div>
            <div className="flex items-center gap-2 shrink-0">
              <button
                type="button"
                onClick={() => {
                  setAutoReminderBanner(null);
                  setActiveTab('board');
                }}
                className="min-h-[34px] rounded-lg bg-emerald-600 px-3 text-xs font-semibold text-white hover:bg-emerald-700"
              >
                Pick Number
              </button>
              <button
                type="button"
                onClick={() => setAutoReminderBanner(null)}
                aria-label="Dismiss reminder"
                className="min-h-[34px] min-w-[34px] grid place-items-center rounded-lg hover:bg-emerald-200/50 dark:hover:bg-emerald-900/50"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
          </div>
        )}

        {/* HOME DASHBOARD */}
        {activeTab === 'home' && (
          <div className="space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-4">
              <div>
                <h1 className="font-display text-2xl font-bold tracking-tight">{activeChallenge.title}</h1>
                <p className="text-sm text-slate-500 dark:text-slate-400">
                  {activeChallenge.currencyCode} · {activeChallenge.status} · 1–365 exact-number challenge
                </p>
              </div>
              <button
                type="button"
                onClick={() => setShowChallengesModal(true)}
                className="min-h-[44px] rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium hover:bg-slate-50 dark:border-slate-800 dark:bg-slate-900 dark:hover:bg-slate-800 whitespace-nowrap shrink-0"
              >
                Switch / Manage Challenges
              </button>
            </div>

            <div className="grid gap-6 lg:grid-cols-12">
              {/* Hero Progress Panel */}
              <section className="lg:col-span-7 rounded-2xl border border-emerald-200 bg-emerald-50/70 p-6 dark:border-emerald-900/60 dark:bg-emerald-950/30">
                <div className="flex items-start justify-between gap-4">
                  <div>
                    <p className="text-xs font-medium text-emerald-800 dark:text-emerald-300">Total Saved</p>
                    <p className="font-num mt-1 text-3xl sm:text-4xl font-bold text-emerald-950 dark:text-emerald-100">
                      {formatCurrencyUnits(metrics.totalSaved, activeChallenge.currencyCode)}
                    </p>
                  </div>
                  <div className="text-right">
                    <p className="text-xs font-medium text-emerald-800 dark:text-emerald-300">Completion</p>
                    <p className="font-num mt-1 text-2xl font-bold text-emerald-700 dark:text-emerald-300">
                      {metrics.completionPercent.toFixed(1)}%
                    </p>
                  </div>
                </div>

                <div className="mt-4 h-3 w-full overflow-hidden rounded-full bg-emerald-200/70 dark:bg-emerald-900/60">
                  <div
                    className="h-full rounded-full bg-emerald-600 transition-all duration-300"
                    style={{ width: `${Math.min(100, metrics.completionPercent)}%` }}
                  />
                </div>

                <div className="mt-5 grid grid-cols-2 gap-4 sm:grid-cols-4">
                  <div>
                    <p className="text-xs text-emerald-800/80 dark:text-emerald-300/80">Target</p>
                    <p className="font-num text-base font-bold text-emerald-950 dark:text-emerald-100">
                      {formatCurrencyUnits(TOTAL_TARGET_UNITS, activeChallenge.currencyCode)}
                    </p>
                  </div>
                  <div>
                    <p className="text-xs text-emerald-800/80 dark:text-emerald-300/80">Remaining</p>
                    <p className="font-num text-base font-bold text-emerald-950 dark:text-emerald-100">
                      {formatCurrencyUnits(metrics.remainingTarget, activeChallenge.currencyCode)}
                    </p>
                  </div>
                  <div>
                    <p className="text-xs text-emerald-800/80 dark:text-emerald-300/80">Completed</p>
                    <p className="font-num text-base font-bold text-emerald-950 dark:text-emerald-100">
                      {metrics.paidCount} / 365
                    </p>
                  </div>
                  <div>
                    <p className="text-xs text-emerald-800/80 dark:text-emerald-300/80">Numbers Left</p>
                    <p className="font-num text-base font-bold text-emerald-950 dark:text-emerald-100">
                      {metrics.remainingCount}
                    </p>
                  </div>
                </div>
              </section>

              {/* Quick Number Selection & Minimal-Tap Save */}
              <section className="lg:col-span-5 rounded-2xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
                <h2 className="font-display text-lg font-semibold">Quick Add Savings</h2>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  Pick any unpaid number directly or enter an exact number (1–365).
                </p>

                {activeChallenge.status === 'ARCHIVED' ? (
                  <p className="mt-4 text-sm text-amber-700 dark:text-amber-400">
                    This challenge is archived. Reopen it to record new payments.
                  </p>
                ) : metrics.unpaid.length === 0 ? (
                  <p className="mt-4 text-sm font-medium text-emerald-700 dark:text-emerald-400">
                    All 365 numbers are completed!
                  </p>
                ) : (
                  <>
                    <div className="mt-3 flex flex-wrap gap-2">
                      {quickSuggestions.map((val) => (
                        <button
                          key={val}
                          type="button"
                          onClick={() => handlePayNumbers([val], `Quick save #${val}`)}
                          className="font-num min-h-[44px] rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-sm font-semibold hover:border-emerald-500 hover:bg-emerald-50 hover:text-emerald-800 dark:border-slate-700 dark:bg-slate-800 dark:hover:border-emerald-500 dark:hover:bg-emerald-950"
                        >
                          Save {formatCurrencyUnits(val, activeChallenge.currencyCode)}
                        </button>
                      ))}
                    </div>

                    <div className="mt-4 flex gap-2">
                      <input
                        type="text"
                        inputMode="numeric"
                        value={quickInput}
                        onChange={(e) => setQuickInput(e.target.value.replace(/\D/g, '').slice(0, 3))}
                        placeholder="Exact # (1–365)"
                        className="font-num min-h-[44px] flex-1 rounded-xl border border-slate-200 bg-white px-3 text-sm outline-none focus:border-emerald-600 dark:border-slate-700 dark:bg-slate-950"
                      />
                      <button
                        type="button"
                        disabled={!typedQuickValid}
                        onClick={() => handlePayNumbers([typedQuick], `Quick save #${typedQuick}`)}
                        className="min-h-[44px] rounded-xl bg-emerald-600 px-4 text-sm font-semibold text-white disabled:opacity-40 hover:bg-emerald-700 whitespace-nowrap shrink-0"
                      >
                        Save Exact
                      </button>
                    </div>
                    {quickInput !== '' && !typedQuickValid && (
                      <p className="mt-1.5 text-xs text-red-600 dark:text-red-400">
                        {typedQuick >= 1 && typedQuick <= 365
                          ? `#${typedQuick} is already paid. Use Cash Matcher to combine other unpaid numbers.`
                          : 'Enter a whole number between 1 and 365.'}
                      </p>
                    )}
                  </>
                )}
              </section>
            </div>

            {/* Quick Actions + Next Reminder */}
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
              <button
                type="button"
                onClick={() => setActiveTab('board')}
                className="flex min-h-[68px] items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 text-left hover:border-emerald-500 dark:border-slate-800 dark:bg-slate-900"
              >
                <Grid3X3 className="h-5 w-5 text-emerald-600 shrink-0" />
                <div>
                  <p className="text-sm font-semibold">View Number Board</p>
                  <p className="text-xs text-slate-500 dark:text-slate-400">Multi-select 1–365 tiles</p>
                </div>
              </button>
              <button
                type="button"
                onClick={() => {
                  setMatcherResult(null);
                  setShowMatcherModal(true);
                }}
                className="flex min-h-[68px] items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 text-left hover:border-emerald-500 dark:border-slate-800 dark:bg-slate-900"
              >
                <Sparkles className="h-5 w-5 text-emerald-600 shrink-0" />
                <div>
                  <p className="text-sm font-semibold">Cash Matcher</p>
                  <p className="text-xs text-slate-500 dark:text-slate-400">Exact subset-sum finder</p>
                </div>
              </button>
              <button
                type="button"
                onClick={() => setActiveTab('history')}
                className="flex min-h-[68px] items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 text-left hover:border-emerald-500 dark:border-slate-800 dark:bg-slate-900"
              >
                <History className="h-5 w-5 text-emerald-600 shrink-0" />
                <div>
                  <p className="text-sm font-semibold">View History</p>
                  <p className="text-xs text-slate-500 dark:text-slate-400">
                    {challengeTransactions.length} audit entry(s)
                  </p>
                </div>
              </button>
              <button
                type="button"
                onClick={() => setActiveTab('settings')}
                className="flex min-h-[68px] items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 text-left hover:border-emerald-500 dark:border-slate-800 dark:bg-slate-900"
              >
                {state.reminderSettings.enabled ? (
                  <Bell className="h-5 w-5 text-emerald-600 shrink-0" />
                ) : (
                  <BellOff className="h-5 w-5 text-slate-400 shrink-0" />
                )}
                <div className="min-w-0">
                  <p className="text-sm font-semibold">Next Reminder</p>
                  <p className="truncate text-xs text-slate-500 dark:text-slate-400">
                    {state.reminderSettings.enabled
                      ? nextReminderDate.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) + ' · Auto · No amount'
                      : 'Paused'}
                  </p>
                </div>
              </button>
            </div>

            {/* Missing Days & Daily Consistency */}
            <section
              className={`rounded-2xl border p-5 ${
                missingDaysInfo.missingDaysCount > 0
                  ? 'border-amber-200 bg-amber-50/60 dark:border-amber-900/60 dark:bg-amber-950/20'
                  : 'border-slate-200 bg-white dark:border-slate-800 dark:bg-slate-900'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="font-display text-base font-semibold">Missing Days & Daily Consistency</h2>
                  <p className="mt-0.5 text-xs text-slate-600 dark:text-slate-300">
                    {missingDaysInfo.missingDaysCount === 0
                      ? `0 missed days since challenge start (${missingDaysInfo.activeSavingDays} active day(s)).`
                      : `${missingDaysInfo.missingDaysCount} missed day(s) out of ${missingDaysInfo.daysSinceStart} day(s) with no saved number.`}
                  </p>
                </div>
                <span
                  className={`rounded-lg px-2.5 py-1 text-xs font-semibold ${
                    missingDaysInfo.savedToday
                      ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                      : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                  }`}
                >
                  {missingDaysInfo.savedToday ? 'Saved today' : 'Not saved today'}
                </span>
              </div>

              {missingDaysInfo.missingDateLabels.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  {missingDaysInfo.missingDateLabels.slice(0, 10).map((label) => (
                    <span
                      key={label}
                      className="font-num rounded-lg border border-amber-300/70 bg-white px-2.5 py-1 text-xs text-slate-700 dark:border-amber-800 dark:bg-slate-900 dark:text-slate-200"
                    >
                      {label}
                    </span>
                  ))}
                  {missingDaysInfo.missingDateLabels.length > 10 && (
                    <span className="self-center text-xs text-slate-500 dark:text-slate-400">
                      +{missingDaysInfo.missingDateLabels.length - 10} more
                    </span>
                  )}
                </div>
              )}
            </section>
          </div>
        )}

        {/* NUMBER BOARD */}
        {activeTab === 'board' && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-1 min-w-[220px] items-center gap-2">
                <div className="relative flex-1">
                  <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400" />
                  <input
                    type="text"
                    inputMode="numeric"
                    value={boardSearch}
                    onChange={(e) => setBoardSearch(e.target.value.replace(/\D/g, '').slice(0, 3))}
                    placeholder="Find number 1–365"
                    className="font-num min-h-[44px] w-full rounded-xl border border-slate-200 bg-white pl-9 pr-3 text-sm outline-none focus:border-emerald-600 dark:border-slate-800 dark:bg-slate-900"
                  />
                </div>
                <button
                  type="button"
                  onClick={() => setSortDesc((v) => !v)}
                  className="min-h-[44px] rounded-xl border border-slate-200 bg-white px-3 text-xs font-medium dark:border-slate-800 dark:bg-slate-900 whitespace-nowrap shrink-0"
                >
                  {sortDesc ? '365 → 1' : '1 → 365'}
                </button>
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                {(['ALL', 'UNPAID', 'PAID'] as BoardFilter[]).map((f) => (
                  <button
                    key={f}
                    type="button"
                    onClick={() => setBoardFilter(f)}
                    className={`min-h-[40px] rounded-lg px-3 text-xs font-medium whitespace-nowrap shrink-0 ${
                      boardFilter === f
                        ? 'bg-slate-900 text-white dark:bg-white dark:text-slate-900'
                        : 'border border-slate-200 bg-white text-slate-600 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-300'
                    }`}
                  >
                    {f === 'ALL'
                      ? 'All (365)'
                      : f === 'UNPAID'
                      ? `Open (${metrics.remainingCount})`
                      : `Paid (${metrics.paidCount})`}
                  </button>
                ))}
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap gap-1.5">
                {BOARD_RANGES.map((r) => (
                  <button
                    key={r.label}
                    type="button"
                    onClick={() => setBoardRange({ min: r.min, max: r.max })}
                    className={`min-h-[36px] rounded-lg px-2.5 text-xs font-medium whitespace-nowrap shrink-0 ${
                      boardRange.min === r.min && boardRange.max === r.max
                        ? 'bg-emerald-600 text-white'
                        : 'bg-slate-200/70 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
                    }`}
                  >
                    {r.label}
                  </button>
                ))}
              </div>

              <div className="flex items-center gap-4 text-xs text-slate-500 dark:text-slate-400">
                <span className="inline-flex items-center gap-1.5">
                  <Check className="h-3.5 w-3.5 text-emerald-600" /> Paid
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <span className="h-3 w-3 rounded border border-slate-400" /> Unpaid
                </span>
                <span className="inline-flex items-center gap-1.5">
                  <CheckCircle2 className="h-3.5 w-3.5 text-blue-600" /> Selected
                </span>
              </div>
            </div>

            <div className="grid grid-cols-4 gap-2 sm:grid-cols-6 md:grid-cols-8 lg:grid-cols-10">
              {visibleBoardNumbers.map((entry) => {
                const isSelected = selectedNumbers.includes(entry.numberValue);
                return (
                  <button
                    key={entry.id}
                    type="button"
                    onClick={() => {
                      if (entry.isPaid) {
                        setInspectedPaid(entry);
                      } else if (activeChallenge.status !== 'ARCHIVED') {
                        setSelectedNumbers((prev) =>
                          prev.includes(entry.numberValue)
                            ? prev.filter((x) => x !== entry.numberValue)
                            : [...prev, entry.numberValue],
                        );
                      }
                    }}
                    className={`flex min-h-[58px] flex-col justify-between rounded-xl border p-2 text-left transition-transform active:scale-95 ${
                      entry.isPaid
                        ? 'border-emerald-500 bg-emerald-50 text-emerald-950 dark:border-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-100'
                        : isSelected
                        ? 'border-blue-600 bg-blue-50 text-blue-950 dark:border-blue-500 dark:bg-blue-950/60 dark:text-blue-100'
                        : 'border-slate-200 bg-white text-slate-900 hover:border-slate-400 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-100'
                    }`}
                  >
                    <div className="flex w-full items-center justify-between text-[10px] font-medium opacity-75">
                      <span>{entry.isPaid ? 'Paid' : isSelected ? 'Picked' : 'Open'}</span>
                      {entry.isPaid && <Check className="h-3.5 w-3.5 text-emerald-600 dark:text-emerald-400" />}
                      {!entry.isPaid && isSelected && (
                        <CheckCircle2 className="h-3.5 w-3.5 text-blue-600 dark:text-blue-400" />
                      )}
                    </div>
                    <span className="font-num text-sm font-bold truncate">
                      {formatCurrencyUnits(entry.numberValue, activeChallenge.currencyCode)}
                    </span>
                  </button>
                );
              })}
            </div>

            {selectedNumbers.length > 0 && (
              <div className="sticky bottom-18 lg:bottom-4 z-20 rounded-2xl border border-blue-200 bg-white p-4 shadow-xl dark:border-blue-900 dark:bg-slate-900">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <p className="text-sm font-semibold">
                      {selectedNumbers.length} selected · Exact total:{' '}
                      <span className="font-num text-emerald-700 dark:text-emerald-400">
                        {formatCurrencyUnits(selectedSum, activeChallenge.currencyCode)}
                      </span>
                    </p>
                    <p className="font-num text-xs text-slate-500 dark:text-slate-400">
                      {[...selectedNumbers].sort((a, b) => a - b).slice(0, 12).join(', ')}
                      {selectedNumbers.length > 12 ? ` +${selectedNumbers.length - 12} more` : ''}
                    </p>
                  </div>
                  <div className="flex flex-1 flex-wrap items-center justify-end gap-2">
                    <input
                      type="text"
                      value={paymentNote}
                      onChange={(e) => setPaymentNote(e.target.value)}
                      placeholder="Optional note"
                      className="min-h-[44px] min-w-[160px] flex-1 sm:flex-initial rounded-xl border border-slate-200 bg-slate-50 px-3 text-sm outline-none dark:border-slate-700 dark:bg-slate-950"
                    />
                    <button
                      type="button"
                      onClick={() => setSelectedNumbers([])}
                      className="min-h-[44px] rounded-xl px-3 text-sm font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                    >
                      Clear
                    </button>
                    <button
                      type="button"
                      onClick={() => handlePayNumbers(selectedNumbers, paymentNote || null)}
                      className="min-h-[44px] rounded-xl bg-emerald-600 px-5 text-sm font-semibold text-white hover:bg-emerald-700 whitespace-nowrap shrink-0"
                    >
                      Confirm Payment
                    </button>
                  </div>
                </div>
              </div>
            )}
          </div>
        )}

        {/* ANALYTICS */}
        {activeTab === 'analytics' && (
          <div className="space-y-6">
            <div>
              <h1 className="font-display text-2xl font-bold">Savings Analytics</h1>
              <p className="text-sm text-slate-500 dark:text-slate-400">
                Computed directly from verified numbers and transaction records
              </p>
            </div>

            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Total Saved</p>
                <p className="font-num mt-1 text-2xl font-bold">
                  {formatCurrencyUnits(metrics.totalSaved, activeChallenge.currencyCode)}
                </p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {metrics.paidCount} / 365 ({metrics.completionPercent.toFixed(1)}%)
                </p>
              </div>
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Remaining Target</p>
                <p className="font-num mt-1 text-2xl font-bold">
                  {formatCurrencyUnits(metrics.remainingTarget, activeChallenge.currencyCode)}
                </p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {metrics.remainingCount} open number(s)
                </p>
              </div>
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Largest Completed</p>
                <p className="font-num mt-1 text-2xl font-bold">
                  {analytics.largest ? formatCurrencyUnits(analytics.largest, activeChallenge.currencyCode) : '—'}
                </p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {metrics.remainingCount} numbers remaining
                </p>
              </div>
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Average Transaction</p>
                <p className="font-num mt-1 text-2xl font-bold">
                  {analytics.paymentCount > 0
                    ? formatCurrencyUnits(Math.round(analytics.avgTx), activeChallenge.currencyCode)
                    : '—'}
                </p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {analytics.paymentCount} payment(s) · {analytics.reversalCount} reversal(s)
                </p>
              </div>
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Active Saving Days</p>
                <p className="font-num mt-1 text-2xl font-bold">{missingDaysInfo.activeSavingDays}</p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  {missingDaysInfo.savedToday ? 'Saved today' : 'Not saved today'}
                </p>
              </div>
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <p className="text-xs text-slate-500 dark:text-slate-400">Missing Days</p>
                <p className="font-num mt-1 text-2xl font-bold">{missingDaysInfo.missingDaysCount}</p>
                <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
                  Out of {missingDaysInfo.daysSinceStart} day(s)
                </p>
              </div>
            </div>

            {missingDaysInfo.missingDateLabels.length > 0 && (
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <h2 className="font-display text-base font-semibold">Missed Saving Days</h2>
                <p className="mt-1.5 text-xs text-slate-600 dark:text-slate-300">
                  {missingDaysInfo.missingDateLabels.slice(0, 15).join(' · ')}
                  {missingDaysInfo.missingDateLabels.length > 15
                    ? ` (+${missingDaysInfo.missingDateLabels.length - 15} more)`
                    : ''}
                </p>
              </div>
            )}

            <div className="grid gap-6 lg:grid-cols-2">
              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <h2 className="font-display text-base font-semibold">Completion Milestones</h2>
                <div className="mt-4 space-y-3">
                  {analytics.milestones.map((m) => (
                    <div key={m.pct}>
                      <div className="flex justify-between text-sm">
                        <span>{m.pct}% Milestone ({m.req} numbers)</span>
                        <span className={`font-num font-semibold ${m.achieved ? 'text-emerald-600' : 'text-slate-500'}`}>
                          {m.achieved ? 'Achieved' : `${metrics.paidCount} / ${m.req}`}
                        </span>
                      </div>
                      <div className="mt-1.5 h-2 overflow-hidden rounded-full bg-slate-100 dark:bg-slate-800">
                        <div
                          className="h-full bg-emerald-600"
                          style={{ width: `${Math.min(100, (metrics.paidCount / m.req) * 100)}%` }}
                        />
                      </div>
                    </div>
                  ))}
                </div>
              </div>

              <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900">
                <h2 className="font-display text-base font-semibold">Monthly Savings</h2>
                {analytics.monthly.length === 0 ? (
                  <p className="mt-3 text-sm text-slate-500 dark:text-slate-400">No payments recorded yet.</p>
                ) : (
                  <div className="mt-4 space-y-3">
                    {analytics.monthly.map(([label, bucket]) => (
                      <div key={label} className="flex items-center justify-between text-sm">
                        <span>{label} · {bucket.count} num(s)</span>
                        <span className="font-num font-semibold">
                          {formatCurrencyUnits(bucket.amount, activeChallenge.currencyCode)}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        )}

        {/* HISTORY */}
        {activeTab === 'history' && (
          <div className="space-y-4">
            <div className="flex items-center justify-between">
              <div>
                <h1 className="font-display text-2xl font-bold">Transaction History</h1>
                <p className="text-sm text-slate-500 dark:text-slate-400">
                  Immutable payment & reversal audit trail
                </p>
              </div>
              <button
                type="button"
                disabled={challengeTransactions.length === 0}
                onClick={handleExportCsv}
                className="inline-flex min-h-[44px] items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 text-sm font-medium disabled:opacity-40 dark:border-slate-800 dark:bg-slate-900"
              >
                <Download className="h-4 w-4" />
                Export CSV
              </button>
            </div>

            {challengeTransactions.length === 0 ? (
              <div className="rounded-2xl border border-slate-200 bg-white p-6 text-sm text-slate-500 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-400">
                No transactions yet. Select any unpaid number on Home or the Number Board to start saving.
              </div>
            ) : (
              <div className="space-y-3">
                {challengeTransactions.map((tx) => {
                  const nums = txNumbersMap.get(tx.transactionId) ?? [];
                  const reversedSet = reversedByOriginalMap.get(tx.transactionId) ?? new Set<number>();
                  const reversible = tx.type === 'PAYMENT' ? nums.filter((n) => !reversedSet.has(n)) : [];
                  return (
                    <div
                      key={tx.transactionId}
                      className="rounded-2xl border border-slate-200 bg-white p-4 dark:border-slate-800 dark:bg-slate-900"
                    >
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <div className="flex items-center gap-2 text-xs font-semibold">
                          <span
                            className={
                              tx.type === 'REVERSAL'
                                ? 'text-amber-700 dark:text-amber-400'
                                : 'text-emerald-700 dark:text-emerald-400'
                            }
                          >
                            {tx.type}
                          </span>
                          <span className="text-slate-400">·</span>
                          <span className="text-slate-500 dark:text-slate-400">
                            {new Date(tx.timestampEpochMs).toLocaleString()}
                          </span>
                          <span className="text-slate-400">·</span>
                          <span className="font-num text-slate-400">ID {tx.transactionId.slice(0, 8)}</span>
                        </div>
                        <span
                          className={`font-num text-base font-bold ${
                            tx.type === 'REVERSAL'
                              ? 'text-amber-700 dark:text-amber-400'
                              : 'text-emerald-700 dark:text-emerald-400'
                          }`}
                        >
                          {tx.type === 'REVERSAL' ? '-' : '+'}
                          {formatCurrencyUnits(tx.totalAmountUnits, tx.currencyCode)}
                        </span>
                      </div>

                      <p className="font-num mt-2 text-sm font-medium">Numbers: {nums.join(', ')}</p>
                      {tx.reversedTransactionId && (
                        <p className="mt-1 text-xs text-amber-700 dark:text-amber-400">
                          Reversal for payment {tx.reversedTransactionId.slice(0, 8)}
                        </p>
                      )}
                      {tx.note && <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">Note: {tx.note}</p>}

                      <div className="mt-2 flex justify-end gap-2">
                        <button
                          type="button"
                          onClick={() => {
                            setEditingTx(tx);
                            setEditNoteDraft(tx.note ?? '');
                          }}
                          className="inline-flex min-h-[36px] items-center gap-1 rounded-lg px-2.5 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                        >
                          <Edit3 className="h-3.5 w-3.5" /> Edit Note
                        </button>
                        {activeChallenge.status !== 'ARCHIVED' && reversible.length > 0 && (
                          <button
                            type="button"
                            onClick={() =>
                              setPendingReversal({
                                originalTxId: tx.transactionId,
                                numbers: reversible,
                                paidAt: tx.timestampEpochMs,
                              })
                            }
                            className="inline-flex min-h-[36px] items-center gap-1 rounded-lg px-2.5 text-xs font-semibold text-amber-700 hover:bg-amber-50 dark:text-amber-400 dark:hover:bg-amber-950/40"
                          >
                            <Undo2 className="h-3.5 w-3.5" /> Undo ({reversible.length})
                          </button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        )}

        {/* SETTINGS */}
        {activeTab === 'settings' && (
          <div className="grid gap-6 lg:grid-cols-2">
            <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-base font-semibold">Challenge Currency (ISO 4217)</h2>
                {activeChallenge.isCurrencyLocked && <Lock className="h-4 w-4 text-slate-400" />}
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {activeChallenge.isCurrencyLocked
                  ? `Locked to ${activeChallenge.currencyCode} after first recorded payment. Existing history is never silently converted.`
                  : `Currently ${activeChallenge.currencyCode}. Editable until the first payment is recorded.`}
              </p>
              <button
                type="button"
                onClick={() => {
                  setCurrencyMode(activeChallenge.isCurrencyLocked ? 'newChallenge' : 'change');
                  setCurrencySearch('');
                  setShowCurrencyModal(true);
                }}
                className="min-h-[44px] w-full rounded-xl border border-slate-200 px-4 text-sm font-medium hover:bg-slate-50 dark:border-slate-700 dark:hover:bg-slate-800"
              >
                {activeChallenge.isCurrencyLocked
                  ? 'Start New Challenge in Another Currency'
                  : `Change Currency (${activeChallenge.currencyCode})`}
              </button>
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900 space-y-3">
              <div className="flex items-center justify-between">
                <h2 className="font-display text-base font-semibold">Daily Reminder Schedule</h2>
                <button
                  type="button"
                  onClick={() =>
                    setState((s) => ({
                      ...s,
                      reminderSettings: { ...s.reminderSettings, enabled: !s.reminderSettings.enabled },
                    }))
                  }
                  className={`min-h-[36px] rounded-lg px-3 text-xs font-semibold ${
                    state.reminderSettings.enabled
                      ? 'bg-emerald-600 text-white'
                      : 'bg-slate-200 text-slate-700 dark:bg-slate-800 dark:text-slate-300'
                  }`}
                >
                  {state.reminderSettings.enabled ? 'Enabled' : 'Paused'}
                </button>
              </div>
              <div className="flex items-center gap-3">
                <label className="text-sm text-slate-600 dark:text-slate-300">Reminder Time:</label>
                <input
                  type="time"
                  value={`${String(state.reminderSettings.hour).padStart(2, '0')}:${String(
                    state.reminderSettings.minute,
                  ).padStart(2, '0')}`}
                  onChange={(e) => {
                    const [hh, mm] = e.target.value.split(':').map((x) => Number.parseInt(x, 10));
                    if (!Number.isNaN(hh) && !Number.isNaN(mm)) {
                      setState((s) => ({
                        ...s,
                        reminderSettings: { ...s.reminderSettings, hour: hh, minute: mm },
                      }));
                    }
                  }}
                  className="font-num min-h-[40px] rounded-lg border border-slate-200 bg-white px-2.5 text-sm dark:border-slate-700 dark:bg-slate-950"
                />
              </div>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                Auto-reminds daily without displaying any monetary amount.
              </p>
              <button
                type="button"
                onClick={() => {
                  const message = buildAmountFreeReminderMessage(missingDaysInfo.missingDaysCount);
                  setAutoReminderBanner(message);
                  setToast(message);
                }}
                className="min-h-[44px] w-full rounded-xl border border-slate-200 px-4 text-sm font-medium hover:bg-slate-50 dark:border-slate-700 dark:hover:bg-slate-800"
              >
                Preview Reminder Notification
              </button>
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900 space-y-3">
              <h2 className="font-display text-base font-semibold">Theme</h2>
              <div className="flex gap-2">
                {(['LIGHT', 'DARK', 'SYSTEM'] as ThemeMode[]).map((mode) => (
                  <button
                    key={mode}
                    type="button"
                    onClick={() => setState((s) => ({ ...s, themeMode: mode }))}
                    className={`inline-flex min-h-[44px] flex-1 items-center justify-center gap-1.5 rounded-xl border text-xs font-semibold ${
                      state.themeMode === mode
                        ? 'border-emerald-600 bg-emerald-50 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-200'
                        : 'border-slate-200 dark:border-slate-700'
                    }`}
                  >
                    {mode === 'LIGHT' && <Sun className="h-4 w-4" />}
                    {mode === 'DARK' && <Moon className="h-4 w-4" />}
                    {mode}
                  </button>
                ))}
              </div>
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-slate-800 dark:bg-slate-900 space-y-3">
              <h2 className="font-display text-base font-semibold">JSON Backup & Restore</h2>
              <div className="grid gap-2 sm:grid-cols-2">
                <button
                  type="button"
                  onClick={handleExportJson}
                  className="inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl bg-emerald-600 px-4 text-sm font-semibold text-white hover:bg-emerald-700"
                >
                  <Download className="h-4 w-4" /> Export JSON
                </button>
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  className="inline-flex min-h-[44px] items-center justify-center gap-2 rounded-xl border border-slate-200 px-4 text-sm font-medium hover:bg-slate-50 dark:border-slate-700 dark:hover:bg-slate-800"
                >
                  <Upload className="h-4 w-4" /> Restore JSON
                </button>
              </div>
              <input ref={fileInputRef} type="file" accept="application/json" className="hidden" onChange={handleFileImport} />
            </section>
          </div>
        )}
      </main>

      {/* Mobile Bottom Tab Bar (5 tabs, compact <= 15% cap) */}
      <nav className="fixed bottom-0 left-0 right-0 z-30 border-t border-slate-200 bg-white/95 backdrop-blur-md dark:border-slate-800 dark:bg-slate-900/95 lg:hidden">
        <div className="grid h-16 grid-cols-5 items-center">
          {(
            [
              ['home', 'Home', Home],
              ['board', 'Board', Grid3X3],
              ['analytics', 'Analytics', BarChart3],
              ['history', 'History', History],
              ['settings', 'Settings', Settings],
            ] as Array<[TabKey, string, React.ComponentType<{ className?: string }>]>
          ).map(([key, label, Icon]) => (
            <button
              key={key}
              type="button"
              onClick={() => setActiveTab(key)}
              className={`flex h-full flex-col items-center justify-center gap-1 text-[10px] font-medium ${
                activeTab === key ? 'text-emerald-600 dark:text-emerald-400' : 'text-slate-500 dark:text-slate-400'
              }`}
            >
              <Icon className="h-5 w-5" />
              <span>{label}</span>
            </button>
          ))}
        </div>
      </nav>

      {/* CASH MATCHER MODAL */}
      {showMatcherModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm">
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-lg font-bold">Cash Matcher (Exact Subset-Sum)</h2>
              <button type="button" onClick={() => setShowMatcherModal(false)} className="min-h-[40px] min-w-[40px] grid place-items-center">
                <X className="h-5 w-5" />
              </button>
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Supports combinations of any length using unpaid numbers only (max{' '}
              {formatCurrencyUnits(metrics.remainingTarget, activeChallenge.currencyCode)}).
            </p>
            <div className="mt-4 flex gap-2">
              <input
                type="text"
                inputMode="numeric"
                value={matcherInput}
                onChange={(e) => setMatcherInput(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder={`Available cash (${activeChallenge.currencyCode})`}
                className="font-num min-h-[44px] flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3 text-sm dark:border-slate-700 dark:bg-slate-950"
              />
              <button
                type="button"
                onClick={handleRunMatcher}
                className="min-h-[44px] rounded-xl bg-emerald-600 px-4 text-sm font-semibold text-white hover:bg-emerald-700"
              >
                Find Exact
              </button>
            </div>

            {matcherResult && (
              <div className="mt-4 max-h-80 space-y-3 overflow-y-auto">
                {matcherResult.kind === 'InvalidAmount' && (
                  <p className="text-sm text-red-600">{matcherResult.message}</p>
                )}
                {matcherResult.kind === 'NoExactCombination' && (
                  <div className="rounded-xl bg-slate-100 p-3 text-sm dark:bg-slate-800">{matcherResult.reason}</div>
                )}
                {matcherResult.kind === 'BudgetExhausted' && (
                  <div className="rounded-xl bg-amber-50 p-3 text-sm text-amber-900 dark:bg-amber-950 dark:text-amber-200">
                    {matcherResult.reason}
                  </div>
                )}
                {(matcherResult.kind === 'ExactMatches' || matcherResult.kind === 'PartialMatches') &&
                  matcherResult.solutions.map((opt) => (
                    <div key={opt.id} className="rounded-xl border border-slate-200 p-3 dark:border-slate-700">
                      <div className="flex items-center justify-between">
                        <span className="text-xs font-semibold text-emerald-700 dark:text-emerald-400">
                          {opt.strategyLabel}
                        </span>
                        <span className="font-num text-sm font-bold">
                          {formatCurrencyUnits(opt.totalUnits, activeChallenge.currencyCode)}
                        </span>
                      </div>
                      <p className="font-num mt-1.5 text-xs text-slate-600 dark:text-slate-300">
                        {opt.numbers.join(' + ')}
                      </p>
                      <div className="mt-2.5 flex gap-2">
                        <button
                          type="button"
                          onClick={() => {
                            setSelectedNumbers(opt.numbers);
                            setShowMatcherModal(false);
                            setActiveTab('board');
                          }}
                          className="min-h-[38px] flex-1 rounded-lg border border-slate-200 text-xs font-medium dark:border-slate-700"
                        >
                          Review on Board
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setShowMatcherModal(false);
                            handlePayNumbers(opt.numbers, 'Cash Matcher exact pay');
                          }}
                          className="min-h-[38px] flex-1 rounded-lg bg-emerald-600 text-xs font-semibold text-white hover:bg-emerald-700"
                        >
                          Pay Exact
                        </button>
                      </div>
                    </div>
                  ))}
              </div>
            )}
          </div>
        </div>
      )}

      {/* CHALLENGE SWITCHER / ARCHIVE / CREATE MODAL */}
      {showChallengesModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm">
          <div className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-lg font-bold">Challenges</h2>
              <button type="button" onClick={() => setShowChallengesModal(false)}>
                <X className="h-5 w-5" />
              </button>
            </div>

            <div className="mt-4 rounded-xl border border-slate-200 p-3 dark:border-slate-800 space-y-2">
              <p className="text-xs font-semibold">Create New Independent Challenge</p>
              <div className="flex gap-2">
                <input
                  type="text"
                  value={newChallengeTitle}
                  onChange={(e) => setNewChallengeTitle(e.target.value)}
                  placeholder="Challenge title"
                  className="min-h-[40px] flex-1 rounded-lg border border-slate-200 px-3 text-sm dark:border-slate-700 dark:bg-slate-950"
                />
                <select
                  value={newChallengeCurrency}
                  onChange={(e) => setNewChallengeCurrency(e.target.value)}
                  className="min-h-[40px] rounded-lg border border-slate-200 bg-white px-2 text-sm dark:border-slate-700 dark:bg-slate-950"
                >
                  {currencies.slice(0, 20).map((c) => (
                    <option key={c.code} value={c.code}>
                      {c.code}
                    </option>
                  ))}
                </select>
                <button
                  type="button"
                  onClick={() => {
                    const { challenge, numbers } = createInitialChallenge(
                      newChallengeTitle || `365 Days Money Saving Challenge (${newChallengeCurrency})`,
                      newChallengeCurrency,
                    );
                    setState((s) => ({
                      ...s,
                      activeChallengeId: challenge.id,
                      challenges: [challenge, ...s.challenges],
                      numbers: [...s.numbers, ...numbers],
                    }));
                    setNewChallengeTitle('');
                    setSelectedNumbers([]);
                    setShowChallengesModal(false);
                    setToast(`Created ${challenge.title} (${challenge.currencyCode})`);
                  }}
                  className="inline-flex min-h-[40px] items-center gap-1 rounded-lg bg-emerald-600 px-3 text-xs font-semibold text-white"
                >
                  <Plus className="h-4 w-4" /> Create
                </button>
              </div>
            </div>

            <div className="mt-4 max-h-72 space-y-2.5 overflow-y-auto">
              {state.challenges.map((ch) => {
                const chNums = state.numbers.filter((n) => n.challengeId === ch.id && n.isPaid);
                const saved = chNums.reduce((acc, n) => acc + n.numberValue, 0);
                const isActive = ch.id === activeChallenge.id;
                return (
                  <div
                    key={ch.id}
                    className={`rounded-xl border p-3 ${
                      isActive
                        ? 'border-emerald-600 bg-emerald-50/50 dark:bg-emerald-950/20'
                        : 'border-slate-200 dark:border-slate-800'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <button
                        type="button"
                        onClick={() => {
                          setState((s) => ({ ...s, activeChallengeId: ch.id }));
                          setSelectedNumbers([]);
                          setShowChallengesModal(false);
                        }}
                        className="text-left flex-1"
                      >
                        <p className="text-sm font-semibold">{ch.title}</p>
                        <p className="font-num text-xs text-slate-500 dark:text-slate-400">
                          {ch.currencyCode} · {ch.status} · {chNums.length}/365 ·{' '}
                          {formatCurrencyUnits(saved, ch.currencyCode)}
                        </p>
                      </button>
                      <div className="flex items-center gap-1">
                        <button
                          type="button"
                          onClick={() =>
                            setState((s) => ({
                              ...s,
                              challenges: s.challenges.map((item) =>
                                item.id === ch.id
                                  ? {
                                      ...item,
                                      status:
                                        item.status === 'ARCHIVED'
                                          ? chNums.length >= 365
                                            ? 'COMPLETED'
                                            : 'ACTIVE'
                                          : 'ARCHIVED',
                                    }
                                  : item,
                              ),
                            }))
                          }
                          className="min-h-[36px] rounded-lg px-2 text-xs font-medium text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800"
                        >
                          <Archive className="h-4 w-4" />
                        </button>
                        {state.challenges.length > 1 && (
                          <button
                            type="button"
                            onClick={() => setPendingDeleteChallengeId(ch.id)}
                            className="min-h-[36px] rounded-lg px-2 text-xs text-red-600 hover:bg-red-50 dark:hover:bg-red-950/30"
                          >
                            <Trash2 className="h-4 w-4" />
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* CURRENCY PICKER MODAL */}
      {showCurrencyModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-sm">
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <div className="flex items-center justify-between">
              <h2 className="font-display text-base font-bold">
                {currencyMode === 'newChallenge' ? 'New Challenge Currency (ISO 4217)' : 'Select Currency'}
              </h2>
              <button type="button" onClick={() => setShowCurrencyModal(false)}>
                <X className="h-5 w-5" />
              </button>
            </div>
            <input
              type="text"
              value={currencySearch}
              onChange={(e) => setCurrencySearch(e.target.value)}
              placeholder="Search code or name (INR, USD, JPY...)"
              className="mt-3 min-h-[42px] w-full rounded-xl border border-slate-200 px-3 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
            <div className="mt-3 max-h-72 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800">
              {currencies
                .filter(
                  (c) =>
                    c.code.toLowerCase().includes(currencySearch.toLowerCase()) ||
                    c.name.toLowerCase().includes(currencySearch.toLowerCase()),
                )
                .map((c) => (
                  <button
                    key={c.code}
                    type="button"
                    onClick={() => {
                      if (currencyMode === 'change' && !activeChallenge.isCurrencyLocked) {
                        setState((s) => ({
                          ...s,
                          challenges: s.challenges.map((ch) =>
                            ch.id === activeChallenge.id ? { ...ch, currencyCode: c.code } : ch,
                          ),
                        }));
                        setToast(`Currency updated to ${c.code}.`);
                      } else {
                        const { challenge, numbers } = createInitialChallenge(
                          `365 Days Money Saving Challenge (${c.code})`,
                          c.code,
                        );
                        setState((s) => ({
                          ...s,
                          activeChallengeId: challenge.id,
                          challenges: [challenge, ...s.challenges],
                          numbers: [...s.numbers, ...numbers],
                        }));
                        setToast(`Started new challenge in ${c.code}.`);
                      }
                      setShowCurrencyModal(false);
                    }}
                    className="flex w-full items-center justify-between py-2.5 text-left text-sm hover:bg-slate-50 dark:hover:bg-slate-800 px-2 rounded-lg"
                  >
                    <div>
                      <p className="font-semibold">{c.code}</p>
                      <p className="text-xs text-slate-500 dark:text-slate-400">
                        {c.name} · {c.fractionDigits} decimal(s)
                      </p>
                    </div>
                  </button>
                ))}
            </div>
          </div>
        </div>
      )}

      {/* PAID TILE DETAIL DIALOG */}
      {inspectedPaid && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <h3 className="font-display text-lg font-bold">Number #{inspectedPaid.numberValue} · Paid</h3>
            <p className="mt-2 text-sm">
              Amount:{' '}
              <span className="font-num font-bold">
                {formatCurrencyUnits(inspectedPaid.numberValue, activeChallenge.currencyCode)}
              </span>
            </p>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Paid on:{' '}
              {inspectedPaid.paidAtEpochMs ? new Date(inspectedPaid.paidAtEpochMs).toLocaleString() : 'Unknown'}
            </p>
            <div className="mt-4 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setInspectedPaid(null)}
                className="min-h-[40px] rounded-lg px-3 text-sm"
              >
                Close
              </button>
              {activeChallenge.status !== 'ARCHIVED' && inspectedPaid.currentTransactionId && (
                <button
                  type="button"
                  onClick={() => {
                    const tile = inspectedPaid;
                    setInspectedPaid(null);
                    setPendingReversal({
                      originalTxId: tile.currentTransactionId!,
                      numbers: [tile.numberValue],
                      paidAt: tile.paidAtEpochMs,
                    });
                  }}
                  className="min-h-[40px] rounded-lg bg-amber-600 px-4 text-sm font-semibold text-white"
                >
                  Undo / Reverse
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* REVERSAL CONFIRMATION */}
      {pendingReversal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <h3 className="font-display text-lg font-bold">Confirm Atomic Reversal</h3>
            <p className="mt-2 text-sm text-slate-600 dark:text-slate-300">
              An immutable REVERSAL entry will be recorded and numbers ({pendingReversal.numbers.join(', ')}) totaling{' '}
              <span className="font-num font-bold">
                {formatCurrencyUnits(
                  pendingReversal.numbers.reduce((a, b) => a + b, 0),
                  activeChallenge.currencyCode,
                )}
              </span>{' '}
              will return to UNPAID.
            </p>
            <input
              type="text"
              value={reversalReason}
              onChange={(e) => setReversalReason(e.target.value)}
              placeholder="Reason (optional)"
              className="mt-3 min-h-[42px] w-full rounded-xl border border-slate-200 px-3 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
            <div className="mt-4 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setPendingReversal(null)}
                className="min-h-[40px] rounded-lg px-3 text-sm"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleConfirmReversal}
                className="min-h-[40px] rounded-lg bg-amber-600 px-4 text-sm font-semibold text-white"
              >
                Confirm Reversal
              </button>
            </div>
          </div>
        </div>
      )}

      {/* EDIT NOTE */}
      {editingTx && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-sm rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <h3 className="font-display text-base font-bold">Edit Note</h3>
            <input
              type="text"
              value={editNoteDraft}
              onChange={(e) => setEditNoteDraft(e.target.value)}
              className="mt-3 min-h-[42px] w-full rounded-xl border border-slate-200 px-3 text-sm dark:border-slate-700 dark:bg-slate-950"
            />
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" onClick={() => setEditingTx(null)} className="px-3 py-2 text-sm">
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setState((s) => ({
                    ...s,
                    transactions: s.transactions.map((t) =>
                      t.transactionId === editingTx.transactionId ? { ...t, note: editNoteDraft.trim() || null } : t,
                    ),
                  }));
                  setEditingTx(null);
                  setToast('Note updated.');
                }}
                className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white"
              >
                Save
              </button>
            </div>
          </div>
        </div>
      )}

      {/* DELETE CHALLENGE CONFIRMATION */}
      {pendingDeleteChallengeId && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <h3 className="font-display text-lg font-bold">Delete Challenge Permanently?</h3>
            <p className="mt-2 text-sm text-slate-600 dark:text-slate-300">
              Archiving is recommended to keep audit history intact. Deleting removes all 365 numbers and transaction
              records for this challenge permanently.
            </p>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" onClick={() => setPendingDeleteChallengeId(null)} className="px-3 py-2 text-sm">
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const delId = pendingDeleteChallengeId;
                  setState((s) => {
                    const remaining = s.challenges.filter((c) => c.id !== delId);
                    const nextActive = s.activeChallengeId === delId ? remaining[0].id : s.activeChallengeId;
                    return {
                      ...s,
                      activeChallengeId: nextActive,
                      challenges: remaining,
                      numbers: s.numbers.filter((n) => n.challengeId !== delId),
                      transactions: s.transactions.filter((t) => t.challengeId !== delId),
                      transactionNumbers: s.transactionNumbers.filter((l) => l.challengeId !== delId),
                    };
                  });
                  setPendingDeleteChallengeId(null);
                  setToast('Challenge purged.');
                }}
                className="rounded-lg bg-red-600 px-4 py-2 text-sm font-semibold text-white"
              >
                Permanently Delete
              </button>
            </div>
          </div>
        </div>
      )}

      {/* RESTORE CONFIRMATION */}
      {pendingRestoreRaw && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <div className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-2xl dark:border-slate-800 dark:bg-slate-900">
            <h3 className="font-display text-lg font-bold">Confirm Backup Restore</h3>
            <p className="mt-2 text-sm text-slate-600 dark:text-slate-300">
              Validated backup with {pendingRestoreRaw.challengeCount} challenge(s), {pendingRestoreRaw.paidCount} paid
              number(s), and {pendingRestoreRaw.txCount} transaction(s). Overwrite local data?
            </p>
            <div className="mt-4 flex justify-end gap-2">
              <button type="button" onClick={() => setPendingRestoreRaw(null)} className="px-3 py-2 text-sm">
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  const parsed = JSON.parse(pendingRestoreRaw.raw) as VaultState;
                  setState(parsed);
                  setSelectedNumbers([]);
                  setPendingRestoreRaw(null);
                  setToast('Backup restored.');
                }}
                className="rounded-lg bg-red-600 px-4 py-2 text-sm font-semibold text-white"
              >
                Overwrite & Restore
              </button>
            </div>
          </div>
        </div>
      )}

      {toast && (
        <div className="fixed bottom-20 left-1/2 z-50 -translate-x-1/2 rounded-xl bg-slate-900 px-4 py-2.5 text-sm font-medium text-white shadow-lg dark:bg-white dark:text-slate-900">
          {toast}
        </div>
      )}
    </div>
  );
}
