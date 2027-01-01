export type ChallengeStatus = 'ACTIVE' | 'COMPLETED' | 'ARCHIVED';
export type TransactionType = 'PAYMENT' | 'REVERSAL';
export type ThemeMode = 'SYSTEM' | 'LIGHT' | 'DARK';

export interface SavingsChallenge {
  id: string;
  title: string;
  currencyCode: string;
  isCurrencyLocked: boolean;
  status: ChallengeStatus;
  createdAtEpochMs: number;
  archivedAtEpochMs: number | null;
  completedAtEpochMs: number | null;
}

export interface ChallengeNumber {
  id: string;
  challengeId: string;
  numberValue: number;
  isPaid: boolean;
  paidAtEpochMs: number | null;
  currentTransactionId: string | null;
}

export interface SavingsTransaction {
  transactionId: string;
  challengeId: string;
  type: TransactionType;
  totalAmountUnits: number;
  currencyCode: string;
  timestampEpochMs: number;
  note: string | null;
  reversedTransactionId: string | null;
}

export interface SavingsTransactionNumber {
  transactionId: string;
  challengeNumberId: string;
  challengeId: string;
  numberValue: number;
}

export interface ReminderSettings {
  enabled: boolean;
  hour: number;
  minute: number;
  lastNotifiedDateStr: string | null;
}

export interface VaultState {
  schemaVersion: number;
  activeChallengeId: string;
  themeMode: ThemeMode;
  challenges: SavingsChallenge[];
  numbers: ChallengeNumber[];
  transactions: SavingsTransaction[];
  transactionNumbers: SavingsTransactionNumber[];
  reminderSettings: ReminderSettings;
}

export interface CashMatchOption {
  id: string;
  numbers: number[];
  totalUnits: number;
  strategyLabel: string;
}

export type CashMatcherResult =
  | { kind: 'ExactMatches'; solutions: CashMatchOption[]; searchExhaustive: boolean }
  | { kind: 'PartialMatches'; solutions: CashMatchOption[]; budgetReached: boolean }
  | { kind: 'NoExactCombination'; reason: string }
  | { kind: 'BudgetExhausted'; reason: string }
  | { kind: 'InvalidAmount'; message: string };
