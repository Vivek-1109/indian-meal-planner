import createClient from "openapi-fetch";
import type { FieldValues, Path, UseFormSetError } from "react-hook-form";
import { clearStoredToken, getActiveToken } from "../lib/storage";
import type { paths } from "./schema";
import type { ApiProblemDetail, FieldValidationError } from "./types";

export class ApiHttpError extends Error {
  readonly status: number;
  readonly code?: string;
  readonly title?: string;
  readonly fieldErrors: FieldValidationError[];

  constructor(status: number, message: string, problem?: ApiProblemDetail) {
    super(message);
    this.name = "ApiHttpError";
    this.status = status;
    this.code = problem?.code;
    this.title = problem?.title;
    this.fieldErrors = problem?.fieldErrors ?? [];
  }
}

let unauthorizedHandler: (() => void) | null = null;

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

const rawBaseUrl = import.meta.env.VITE_API_BASE_URL ?? "";
const resolvedBaseUrl =
  rawBaseUrl.trim() !== ""
    ? rawBaseUrl.replace(/\/$/, "")
    : typeof window !== "undefined" &&
        window.location?.origin &&
        window.location.origin !== "null"
      ? window.location.origin
      : "http://localhost";

export const apiClient = createClient<paths>({
  baseUrl: resolvedBaseUrl,
  fetch: (input) => globalThis.fetch(input),
});

apiClient.use({
  onRequest({ request }) {
    const token = getActiveToken();
    if (token) {
      request.headers.set("Authorization", `Bearer ${token}`);
    }
    return request;
  },
  onResponse({ response }) {
    if (response.status === 401 && !response.url.includes("/api/v1/auth/")) {
      clearStoredToken();
      unauthorizedHandler?.();
    }
    return response;
  },
});

export function unwrap<T>(result: {
  data?: T;
  error?: ApiProblemDetail;
  response: Response;
}): T {
  if (result.error !== undefined || !result.response.ok) {
    const problem = result.error;
    const message =
      problem?.detail ||
      problem?.title ||
      `Request failed (${result.response.status})`;
    throw new ApiHttpError(result.response.status, message, problem);
  }
  return result.data as T;
}

export function applyServerFieldErrors<TFieldValues extends FieldValues>(
  err: unknown,
  setError: UseFormSetError<TFieldValues>,
  fieldMap?: Record<string, Path<TFieldValues>>,
): string | null {
  if (!(err instanceof ApiHttpError)) {
    return err instanceof Error ? err.message : "Something went wrong";
  }
  let mappedAny = false;
  for (const fe of err.fieldErrors) {
    const rawName = fe.field ?? "";
    const msg = fe.message ?? "Invalid value";
    const target = fieldMap?.[rawName] ?? (rawName as Path<TFieldValues>);
    if (target) {
      setError(target, { type: "server", message: msg });
      mappedAny = true;
    }
  }
  return mappedAny && err.fieldErrors.length > 0 ? null : err.message;
}
