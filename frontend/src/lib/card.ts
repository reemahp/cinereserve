/** "4 2424 2424..." -> "4242 4242 4242 4242" (groups of 4, digits only, max 19 digits). */
export const formatCardNumber = (value: string): string =>
  value.replace(/\D/g, "").slice(0, 19).replace(/(\d{4})(?=\d)/g, "$1 ");

/** "1240" -> "12/40" */
export const formatExpiry = (value: string): string => {
  const digits = value.replace(/\D/g, "").slice(0, 4);
  return digits.length > 2 ? `${digits.slice(0, 2)}/${digits.slice(2)}` : digits;
};

/** Seconds from `now` until `iso`, never below 0. */
export const secondsUntil = (iso: string, now: number = Date.now()): number =>
  Math.max(0, Math.floor((new Date(iso).getTime() - now) / 1000));
