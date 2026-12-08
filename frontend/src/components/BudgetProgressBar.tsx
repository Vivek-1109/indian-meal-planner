import { formatPaiseToInr } from "../lib/format";

export function BudgetProgressBar({
  totalPaise,
  spentPaise,
  committedPaise,
  label = "Monthly budget progress",
}: {
  totalPaise: number;
  spentPaise: number;
  committedPaise: number;
  label?: string;
}) {
  const safeTotal = Math.max(1, totalPaise);
  const spentPct = Math.min(100, Math.round((spentPaise / safeTotal) * 100));
  const committedPct = Math.min(100 - spentPct, Math.round((committedPaise / safeTotal) * 100));
  const usedPct = Math.min(100, spentPct + committedPct);

  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between text-xs font-medium text-stone-700">
        <span>{label}</span>
        <span>{usedPct}% allocated</span>
      </div>
      <div
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={usedPct}
        className="flex h-3.5 w-full overflow-hidden rounded-full bg-stone-200 ring-1 ring-stone-300"
      >
        {spentPct > 0 && (
          <div
            style={{ width: `${spentPct}%` }}
            className="h-full bg-emerald-700 transition-all"
            title={`Spent: ${formatPaiseToInr(spentPaise) ?? "-"}`}
          />
        )}
        {committedPct > 0 && (
          <div
            style={{ width: `${committedPct}%` }}
            className="h-full bg-amber-600 transition-all"
            title={`Committed: ${formatPaiseToInr(committedPaise) ?? "-"}`}
          />
        )}
      </div>
      <div className="flex flex-wrap gap-4 text-xs text-stone-700">
        <span className="inline-flex items-center gap-1.5">
          <span className="h-2.5 w-2.5 rounded-sm bg-emerald-700" aria-hidden="true" />
          Spent {formatPaiseToInr(spentPaise) ?? "-"}
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="h-2.5 w-2.5 rounded-sm bg-amber-600" aria-hidden="true" />
          Committed {formatPaiseToInr(committedPaise) ?? "-"}
        </span>
      </div>
    </div>
  );
}

