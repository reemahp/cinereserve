import { describe, expect, it } from "vitest";
import { formatCardNumber, formatExpiry, secondsUntil } from "./card";

describe("card input helpers", () => {
  it("groups card digits in fours and drops everything else", () => {
    expect(formatCardNumber("4242424242424242")).toBe("4242 4242 4242 4242");
    expect(formatCardNumber("4242-42x42")).toBe("4242 4242");
    expect(formatCardNumber("1".repeat(25)).replace(/ /g, "")).toHaveLength(19);
  });

  it("adds the slash in MM/YY", () => {
    expect(formatExpiry("12")).toBe("12");
    expect(formatExpiry("1240")).toBe("12/40");
    expect(formatExpiry("12/409")).toBe("12/40");
  });

  it("counts down and never goes negative", () => {
    const now = Date.parse("2026-01-01T10:00:00Z");
    expect(secondsUntil("2026-01-01T10:01:30Z", now)).toBe(90);
    expect(secondsUntil("2026-01-01T09:00:00Z", now)).toBe(0);
  });
});
