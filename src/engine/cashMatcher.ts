import type { CashMatchOption, CashMatcherResult } from '../types/vault';

/**
 * Exact bounded subset-sum solver for unpaid numbers (1..365) with unlimited cardinality.
 * Uses packed BigInt bitset DP for exact mathematical feasibility + minCount DP.
 */
export function solveCashMatcher(
  requestedAmount: number,
  unpaidNumbers: number[],
  options: { maxSolutions?: number; stage1BudgetMs?: number; totalBudgetMs?: number; maxSteps?: number } = {},
): CashMatcherResult {
  const maxSolutions = options.maxSolutions ?? 6;
  const stage1BudgetMs = options.stage1BudgetMs ?? 200;
  const totalBudgetMs = options.totalBudgetMs ?? 350;
  const maxSteps = options.maxSteps ?? 25_000;

  if (!Number.isInteger(requestedAmount) || requestedAmount <= 0) {
    return { kind: 'InvalidAmount', message: 'Enter a whole amount greater than 0.' };
  }

  const allUnpaid = Array.from(new Set(unpaidNumbers.filter((n) => Number.isInteger(n) && n >= 1 && n <= 365)));
  const unpaidTotal = allUnpaid.reduce((acc, n) => acc + n, 0);
  const candidates = allUnpaid.filter((n) => n <= requestedAmount).sort((a, b) => a - b);

  if (candidates.length === 0 || requestedAmount > unpaidTotal) {
    return {
      kind: 'NoExactCombination',
      reason:
        requestedAmount > unpaidTotal
          ? 'Requested amount exceeds your remaining unpaid target.'
          : 'No unpaid numbers are small enough to combine for this amount.',
    };
  }

  const candidateSum = candidates.reduce((acc, n) => acc + n, 0);
  if (candidateSum < requestedAmount) {
    return {
      kind: 'NoExactCombination',
      reason: 'No exact combination exists among currently unpaid numbers.',
    };
  }

  const startMs = performance.now();
  const stage1Deadline = startMs + stage1BudgetMs;
  const totalDeadline = startMs + totalBudgetMs;

  const target = requestedAmount;
  const mask = (1n << BigInt(target + 1)) - 1n;
  let reach = 1n;
  const snapshots: bigint[] = new Array(candidates.length);

  const INF = 1_000_000;
  const minCount = new Int32Array(target + 1).fill(INF);
  minCount[0] = 0;
  let minCountDone = true;
  let runningSum = 0;

  for (let i = 0; i < candidates.length; i++) {
    if (stage1BudgetMs <= 0 || performance.now() > stage1Deadline) {
      return {
        kind: 'BudgetExhausted',
        reason: 'Performance budget reached before feasibility could be determined. Try a smaller amount or select manually.',
      };
    }

    const v = candidates[i];
    runningSum = Math.min(target, runningSum + v);
    reach = (reach | (reach << BigInt(v))) & mask;
    snapshots[i] = reach;

    if (minCountDone) {
      for (let s = runningSum; s >= v; s--) {
        const prev = minCount[s - v];
        if (prev !== INF && prev + 1 < minCount[s]) {
          minCount[s] = prev + 1;
        }
      }
      if (performance.now() > stage1Deadline) {
        minCountDone = false;
      }
    }
  }

  const testBit = (bits: bigint, idx: number): boolean => idx >= 0 && ((bits >> BigInt(idx)) & 1n) === 1n;

  if (!testBit(reach, target)) {
    return {
      kind: 'NoExactCombination',
      reason: 'No exact combination of currently unpaid numbers adds up to this amount.',
    };
  }

  const solutions = new Map<string, CashMatchOption>();
  let budgetReached = false;
  let steps = 0;

  const addSolution = (nums: number[], label: string) => {
    const sorted = [...nums].sort((a, b) => b - a);
    const id = sorted.join('-');
    if (!solutions.has(id) && sorted.reduce((a, b) => a + b, 0) === target) {
      solutions.set(id, { id, numbers: sorted, totalUnits: target, strategyLabel: label });
    }
  };

  if (target <= 365 && candidates.includes(target)) {
    addSolution([target], 'Exact single number');
  }

  if (minCountDone && minCount[target] !== INF && solutions.size < maxSolutions) {
    const opt: number[] = [];
    let rem = target;
    let needed = minCount[target];
    for (let i = candidates.length - 1; i >= 0 && rem > 0; i--) {
      const v = candidates[i];
      if (v <= rem) {
        const remAfter = rem - v;
        const validTake = i === 0 ? remAfter === 0 : testBit(snapshots[i - 1], remAfter);
        if (validTake && minCount[remAfter] + 1 === needed) {
          opt.push(v);
          rem = remAfter;
          needed--;
        }
      }
    }
    if (rem === 0) {
      addSolution(opt, opt.length === 1 ? 'Exact single number' : `Fewest numbers (${opt.length})`);
    }
  }

  const greedyOracle = (preferHigh: boolean): number[] | null => {
    const res: number[] = [];
    let rem = target;
    for (let i = candidates.length - 1; i >= 0 && rem > 0; i--) {
      const v = candidates[i];
      const canSkip = i > 0 && testBit(snapshots[i - 1], rem);
      const canTake = v <= rem && (rem === v || (i > 0 && testBit(snapshots[i - 1], rem - v)));
      if (preferHigh ? canTake : !canSkip && canTake) {
        res.push(v);
        rem -= v;
      }
    }
    return rem === 0 ? res : null;
  };

  if (solutions.size < maxSolutions) {
    const hi = greedyOracle(true);
    if (hi) addSolution(hi, `Largest tiles first (${hi.length})`);
  }
  if (solutions.size < maxSolutions) {
    const lo = greedyOracle(false);
    if (lo) addSolution(lo, `Clear smaller tiles (${lo.length})`);
  }

  if (solutions.size < maxSolutions) {
    const current: number[] = [];
    const dfs = (idx: number, rem: number, preferHigh: boolean) => {
      if (solutions.size >= maxSolutions) return;
      if (performance.now() > totalDeadline || steps >= maxSteps) {
        budgetReached = true;
        return;
      }
      steps++;
      if (rem === 0) {
        addSolution(current, current.length <= 3 ? `Compact mix (${current.length})` : `Balanced mix (${current.length})`);
        return;
      }
      if (idx < 0 || rem < 0 || !testBit(snapshots[idx], rem)) return;

      const v = candidates[idx];
      const canTake = rem >= v && (rem === v || (idx > 0 && testBit(snapshots[idx - 1], rem - v)));
      const canSkip = idx > 0 && testBit(snapshots[idx - 1], rem);

      if (preferHigh) {
        if (canTake) {
          current.push(v);
          dfs(idx - 1, rem - v, preferHigh);
          current.pop();
        }
        if (!budgetReached && solutions.size < maxSolutions && canSkip) {
          dfs(idx - 1, rem, preferHigh);
        }
      } else {
        if (canSkip) {
          dfs(idx - 1, rem, preferHigh);
        }
        if (!budgetReached && solutions.size < maxSolutions && canTake) {
          current.push(v);
          dfs(idx - 1, rem - v, preferHigh);
          current.pop();
        }
      }
    };
    dfs(candidates.length - 1, target, false);
    if (!budgetReached && solutions.size < maxSolutions) {
      dfs(candidates.length - 1, target, true);
    }
  }

  const ordered = Array.from(solutions.values()).sort(
    (a, b) => a.numbers.length - b.numbers.length || (b.numbers[0] ?? 0) - (a.numbers[0] ?? 0),
  );

  if (budgetReached && ordered.length < maxSolutions) {
    return { kind: 'PartialMatches', solutions: ordered, budgetReached: true };
  }
  return { kind: 'ExactMatches', solutions: ordered, searchExhaustive: !budgetReached };
}
