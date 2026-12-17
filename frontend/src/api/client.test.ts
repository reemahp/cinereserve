import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, request, tokenStore } from "./client";

function mockFetch(status: number, body: unknown) {
  const fn = vi.fn().mockResolvedValue(
    new Response(body === undefined ? null : JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fn);
  return fn;
}

afterEach(() => {
  vi.unstubAllGlobals();
  tokenStore.clear();
});

describe("request()", () => {
  it("prefixes /api, sends JSON, the token and the idempotency key", async () => {
    tokenStore.set("abc");
    const fetch = mockFetch(201, { id: 7 });

    const result = await request<{ id: number }>("/bookings", { method: "POST", body: { a: 1 }, idempotencyKey: "k-1" });

    expect(result).toEqual({ id: 7 });
    const [url, init] = fetch.mock.calls[0];
    expect(url).toBe("/api/bookings");
    expect(init.headers).toMatchObject({
      Authorization: "Bearer abc",
      "Content-Type": "application/json",
      "Idempotency-Key": "k-1",
    });
    expect(init.body).toBe('{"a":1}');
  });

  it("turns the server's error JSON into an ApiError with code and details", async () => {
    mockFetch(409, { code: "SEAT_UNAVAILABLE", message: "Taken", details: ["A5"] });

    const error = await request("/bookings").catch((e) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({ status: 409, code: "SEAT_UNAVAILABLE", message: "Taken", details: ["A5"] });
  });

  it("reports a network failure as code NETWORK", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("Failed to fetch")));
    await expect(request("/movies")).rejects.toMatchObject({ status: 0, code: "NETWORK" });
  });

  it("clears the token when the server answers 401", async () => {
    tokenStore.set("expired");
    mockFetch(401, { code: "UNAUTHORIZED", message: "Authentication required" });
    await expect(request("/bookings/me")).rejects.toMatchObject({ status: 401 });
    expect(tokenStore.get()).toBeNull();
  });
});
