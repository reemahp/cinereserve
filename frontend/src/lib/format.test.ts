import { describe, expect, it } from "vitest";
import { dayKey, formatDuration, formatMoney, groupBy } from "./format";

describe("format helpers", () => {
  it("formats rupees without decimals", () => {
    expect(formatMoney(280)).toBe("₹280");
    expect(formatMoney(1500)).toBe("₹1,500");
  });

  it("formats durations", () => {
    expect(formatDuration(128)).toBe("2h 8m");
    expect(formatDuration(45)).toBe("45m");
  });

  it("groups items by a key, keeping order", () => {
    const groups = groupBy([{ t: "a", n: 1 }, { t: "b", n: 2 }, { t: "a", n: 3 }], (x) => x.t);
    expect(Object.keys(groups)).toEqual(["a", "b"]);
    expect(groups.a.map((x) => x.n)).toEqual([1, 3]);
  });

  it("dayKey uses the local calendar day", () => {
    const d = new Date(2026, 10, 1, 23, 30); // 1 Nov, local time
    expect(dayKey(d.toISOString())).toBe("2026-11-01");
  });
});
