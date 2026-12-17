/*
  LESSON 3 (calling your API): one small wrapper around fetch() that every API call goes through.
  It does the boring, repeated work in ONE place:
    - adds the "/api" prefix
    - sends JSON and parses JSON
    - attaches the JWT as "Authorization: Bearer <token>"
    - turns every failure into one predictable ApiError that the UI can show

  fetch() vs Axios: fetch is built into the browser, Axios is a library with a few extras
  (automatic JSON errors, interceptors). Our wrapper gives you the same convenience with zero
  dependencies. Swapping to Axios later only means rewriting this file.
*/

const BASE_URL = `${import.meta.env.VITE_API_URL ?? ""}/api`;

/** Full URL of an API path, for things that do not go through request() (e.g. EventSource). */
export const apiUrl = (path: string): string => `${BASE_URL}${path}`;
const TOKEN_KEY = "cinereserve_token";

/**
 * Where do we keep the JWT? localStorage survives page reloads, so the user stays logged in.
 * Trade-off (important to know): any JavaScript on the page can read localStorage, so an XSS bug
 * could steal the token. See docs/ARCHITECTURE.md section 11 for the hardened alternative.
 * The try/catch is because browsers can block storage (private mode, strict settings).
 */
export const tokenStore = {
  get(): string | null {
    try {
      return localStorage.getItem(TOKEN_KEY);
    } catch {
      return null;
    }
  },
  set(token: string): void {
    try {
      localStorage.setItem(TOKEN_KEY, token);
    } catch {
      /* ignore: the user simply has to log in again next time */
    }
  },
  clear(): void {
    try {
      localStorage.removeItem(TOKEN_KEY);
    } catch {
      /* ignore */
    }
  },
};

/** The error type the whole UI understands. `code` matches the backend's error codes. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details: string[];

  constructor(status: number, code: string, message: string, details: string[] = []) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.details = details;
  }
}

/** Anything that throws becomes an ApiError, so components only ever handle one error type. */
export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error;
  const message = error instanceof Error ? error.message : "Something went wrong";
  return new ApiError(0, "UNKNOWN", message);
}

// AuthContext registers a function here; we call it when the server says our token is no longer valid.
let onUnauthorized: (() => void) | null = null;
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  onUnauthorized = handler;
}

interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  body?: unknown;
  /** Makes a POST safe to retry: the server answers a repeat with the first result (see newIdempotencyKey). */
  idempotencyKey?: string;
}

/**
 * A random key for one user action ("hold these seats", "pay this booking"). Send the SAME key when
 * you retry the same action after a network error; make a NEW key for a new action.
 */
export function newIdempotencyKey(): string {
  return typeof crypto !== "undefined" && "randomUUID" in crypto
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = "GET", body, idempotencyKey } = options;

  // Destructuring + default value (LESSON 1): `method` is "GET" unless the caller says otherwise.
  const headers: Record<string, string> = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  const token = tokenStore.get();
  if (token) headers.Authorization = `Bearer ${token}`;
  if (idempotencyKey) headers["Idempotency-Key"] = idempotencyKey;

  let response: Response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    // fetch() only REJECTS when the network itself fails (server down, offline).
    throw new ApiError(0, "NETWORK", "Cannot reach the server. Is the backend running on port 8080?");
  }

  // fetch() does NOT reject on 404/409/500 - we must check response.ok ourselves.
  if (!response.ok) {
    let code = "HTTP_" + response.status;
    let message = response.statusText || "Request failed";
    let details: string[] = [];
    try {
      const err = await response.json(); // our backend always answers errors with {code, message, details}
      code = err.code ?? code;
      message = err.message ?? message;
      details = err.details ?? [];
    } catch {
      /* the body was not JSON; keep the defaults */
    }
    // A 401 while we HAD a token means it expired or is invalid: log the user out.
    if (response.status === 401 && token) {
      tokenStore.clear();
      onUnauthorized?.();
    }
    if (response.status === 429 && code === "HTTP_429") {
      message = "Too many requests. Please wait a moment and try again.";
    }
    throw new ApiError(response.status, code, message, details);
  }

  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}
