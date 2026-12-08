import { AlertTriangle } from "lucide-react";
import { STRINGS } from "../lib/strings";

export function AllergyDisclaimer({ compact = false }: { compact?: boolean }) {
  return (
    <aside
      role="note"
      className={`flex items-start gap-2.5 rounded-xl border border-amber-300 bg-amber-50 text-amber-950 ${
        compact ? "px-3 py-2 text-xs" : "p-3.5 text-sm"
      }`}
    >
      <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-700" aria-hidden="true" />
      <p>{STRINGS.disclaimers.allergen}</p>
    </aside>
  );
}

