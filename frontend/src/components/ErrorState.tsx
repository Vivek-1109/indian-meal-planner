import { RefreshCw } from "lucide-react";
import { ApiHttpError } from "../api/client";
import { STRINGS } from "../lib/strings";
import { ForbiddenView } from "./ForbiddenView";

export function ErrorState({
  error,
  onRetry,
}: {
  error: unknown;
  onRetry?: () => void;
}) {
  if (error instanceof ApiHttpError && error.status === 403) {
    return <ForbiddenView />;
  }
  const message =
    error instanceof Error ? error.message : "Could not load data from the server.";
  return (
    <div
      role="alert"
      className="rounded-2xl border border-rose-200 bg-rose-50 p-4 text-rose-950"
    >
      <p className="text-sm font-medium">{message}</p>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="mt-3 inline-flex min-h-10 items-center gap-2 rounded-lg border border-rose-300 bg-white px-3.5 py-2 text-xs font-semibold text-rose-900 hover:bg-rose-100"
        >
          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
          {STRINGS.common.retry}
        </button>
      )}
    </div>
  );
}

