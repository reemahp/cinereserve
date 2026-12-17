import type { ApiError } from "../api/client";

interface Props {
  error: ApiError | string;
  onRetry?: () => void;
}

/** Every network call also needs an error state. This is the one shared way to show it. */
export function ErrorMessage({ error, onRetry }: Props) {
  const message = typeof error === "string" ? error : error.message;
  const details = typeof error === "string" ? [] : error.details;

  return (
    <div className="rounded-lg border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800" role="alert">
      <p className="font-medium">{message}</p>
      {details.length > 0 && <p className="mt-1">Details: {details.join(", ")}</p>}
      {onRetry && (
        <button onClick={onRetry} className="mt-2 font-semibold underline hover:no-underline">
          Try again
        </button>
      )}
    </div>
  );
}
