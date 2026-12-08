const INR_FORMATTER = new Intl.NumberFormat("en-IN", {
  style: "currency",
  currency: "INR",
  minimumFractionDigits: 0,
  maximumFractionDigits: 2,
});

export function formatPaiseToInr(paise: number | null | undefined): string | null {
  if (paise === null || paise === undefined || Number.isNaN(paise)) {
    return null;
  }
  return INR_FORMATTER.format(paise / 100);
}

export function formatCostOrRange(opts: {
  exactPaise?: number | null;
  lowPaise?: number | null;
  highPaise?: number | null;
  priceMissing?: boolean;
}): string {
  const { exactPaise, lowPaise, highPaise, priceMissing } = opts;
  if (priceMissing && (lowPaise == null || highPaise == null)) {
    return "Price unavailable";
  }
  if (lowPaise != null && highPaise != null) {
    if (lowPaise === highPaise) {
      return formatPaiseToInr(lowPaise) ?? "Price unavailable";
    }
    return `${formatPaiseToInr(lowPaise)} – ${formatPaiseToInr(highPaise)}${priceMissing ? " (est.)" : ""}`;
  }
  if (priceMissing) {
    return "Price unavailable";
  }
  return formatPaiseToInr(exactPaise) ?? "Price unavailable";
}

export function formatSourceLabel(source?: string | null): string {
  switch (source) {
    case "GOVT_RETAIL":
      return "Govt retail";
    case "MANDI_ADJUSTED":
      return "Mandi-adjusted";
    case "MANUAL":
      return "Manual";
    case "USER_ENTERED":
      return "User-entered";
    case "VENDOR_VERIFIED":
      return "Vendor verified";
    case "CATEGORY_MEDIAN_FALLBACK":
      return "Category estimate";
    default:
      return "No data";
  }
}

export function formatConfidenceMeta(confidence?: string | null): {
  label: string;
  symbol: string;
  toneClass: string;
} {
  switch (confidence) {
    case "HIGH":
      return {
        label: "High confidence",
        symbol: "●",
        toneClass: "bg-emerald-100 text-emerald-900 border-emerald-300",
      };
    case "MEDIUM":
      return {
        label: "Medium confidence",
        symbol: "◐",
        toneClass: "bg-amber-100 text-amber-900 border-amber-300",
      };
    case "LOW":
      return {
        label: "Low confidence",
        symbol: "○",
        toneClass: "bg-orange-100 text-orange-900 border-orange-300",
      };
    default:
      return {
        label: "No data",
        symbol: "!",
        toneClass: "bg-stone-200 text-stone-900 border-stone-400",
      };
  }
}

export function toIsoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

export function currentYearMonth(now = new Date()): string {
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
}

export function addDaysIso(isoDate: string, deltaDays: number): string {
  const [y, m, d] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(y!, (m! - 1), d!));
  dt.setUTCDate(dt.getUTCDate() + deltaDays);
  return dt.toISOString().slice(0, 10);
}

export function daysBetweenInclusive(startIso: string, endIso: string): number {
  const [sy, sm, sd] = startIso.split("-").map(Number);
  const [ey, em, ed] = endIso.split("-").map(Number);
  const s = Date.UTC(sy!, sm! - 1, sd!);
  const e = Date.UTC(ey!, em! - 1, ed!);
  return Math.floor((e - s) / 86_400_000) + 1;
}

export function computeWindowPreset(
  preset: "this_week" | "next_7" | "rest_of_month",
  today = new Date(),
): { startDate: string; endDate: string } {
  const startDate = toIsoDate(today);
  if (preset === "next_7") {
    return { startDate, endDate: addDaysIso(startDate, 6) };
  }
  if (preset === "this_week") {
    const day = today.getDay(); // 0=Sun..6=Sat
    const daysToSunday = day === 0 ? 0 : 7 - day;
    return { startDate, endDate: addDaysIso(startDate, daysToSunday) };
  }
  const lastDay = new Date(today.getFullYear(), today.getMonth() + 1, 0);
  const daysLeft = daysBetweenInclusive(startDate, toIsoDate(lastDay));
  const clampedDays = Math.min(31, Math.max(1, daysLeft));
  return { startDate, endDate: addDaysIso(startDate, clampedDays - 1) };
}

export function formatReadableDate(isoDate: string): string {
  const [y, m, d] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(y!, m! - 1, d!));
  return dt.toLocaleDateString("en-IN", {
    weekday: "short",
    day: "numeric",
    month: "short",
    timeZone: "UTC",
  });
}

export function formatSlotName(slot?: string): string {
  switch (slot) {
    case "BREAKFAST":
      return "Breakfast";
    case "LUNCH":
      return "Lunch";
    case "DINNER":
      return "Dinner";
    case "SNACK":
      return "Snack";
    default:
      return slot ?? "";
  }
}

export function formatRoleName(role?: string): string {
  switch (role) {
    case "STAPLE":
      return "Staple";
    case "DAL_OR_PROTEIN":
      return "Dal / Protein";
    case "SABZI":
      return "Sabzi";
    case "SIDE":
      return "Side";
    case "BREAKFAST_MAIN":
      return "Main";
    case "SNACK":
      return "Snack";
    case "BEVERAGE":
      return "Beverage";
    default:
      return role ?? "";
  }
}

