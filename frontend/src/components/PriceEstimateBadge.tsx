import { formatConfidenceMeta, formatSourceLabel } from "../lib/format";

export function PriceEstimateBadge({
  confidence,
  source,
  priceMissing,
}: {
  confidence?: string | null;
  source?: string | null;
  priceMissing?: boolean;
}) {
  const effectiveConf = priceMissing ? "NONE" : confidence;
  const meta = formatConfidenceMeta(effectiveConf);
  const srcLabel = source ? formatSourceLabel(source) : null;

  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-xs font-medium ${meta.toneClass}`}
    >
      <span aria-hidden="true">{meta.symbol}</span>
      <span>{srcLabel ? `${srcLabel} · ${meta.label}` : meta.label}</span>
    </span>
  );
}

