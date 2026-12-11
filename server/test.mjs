// Overnight tests — no key, no network. The fixtures are the real CoinGecko
// responses the 2026-12-11 spike published its numbers from (fetched
// 2026-12-11 11:57-11:58 UTC), and the first job of this file is to prove
// the shipped mathematics reproduces every one of those numbers exactly,
// not approximately. Then the edges the spike met live, as synthetic cases:
// dead hours, a 37-hour coin, a flat line, anomalous wicks, a mint that is
// only somebody else's quote.
import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import {
  analyze, normaliseCandles, windows, windowStats, wakeRate, wakeCurve,
  suggestedThreshold, crossings, verdictHash, anomalousWicks, pct, RULES,
} from "./math.mjs";
import { isSolanaAddress, parsePool, selectMainPool, nameIsShowable, assetLinks, PACKAGE } from "./api-core.mjs";

const fix = (n) => JSON.parse(readFileSync(new URL(`./test-fixtures/${n}`, import.meta.url), "utf8"));
const candles = (n) => normaliseCandles(fix(`ohlcv-hour-${n}.json`).data.attributes.ohlcv_list);
const spike = fix("spike-final-2026-12-11.json");
const near = (a, b, what) => assert.ok(a != null && Math.abs(a - b) < 1e-12, `${what}: ${a} vs spike ${b}`);

// ---- every spike number, every coin, exact ----
for (const [name, s] of Object.entries(spike)) {
  test(`spike 2026-12-11 reproduced exactly: ${name}`, () => {
    const a = analyze(candles(name));
    assert.equal(a.candles, s.candles);
    assert.equal(a.anomalous.count, s.anomalousWicks);
    assert.equal(a.spanHours, s.spanH);
    near(a.normalHour.p50, s.normalHourP50, "normalHour p50");
    near(a.normalHour.p90, s.normalHourP90, "normalHour p90");
    assert.equal(a.normalHour.n, s.hourRetN);
    const check = (mine, theirs, label) => {
      if (!theirs) { assert.equal(mine, null, label); return; }
      assert.equal(mine.n, theirs.n, `${label} n`);
      near(mine.dipMedian, theirs.worstMed, `${label} median dip`);
      near(mine.dipP10, theirs.worstP10, `${label} p10`);
      near(mine.dipWorst, theirs.worstMin, `${label} worst`);
      near(mine.dipped20.share, theirs.dip20, `${label} dip20`);
      near(mine.dipped30.share, theirs.dip30, `${label} dip30`);
      near(mine.dipped50.share, theirs.dip50, `${label} dip50`);
      near(mine.endMedian, theirs.endMed, `${label} end median`);
      near(mine.wokeDown20.share, theirs.endDown20, `${label} woke down`);
      near(mine.wokeUp20.share, theirs.endUp20, `${label} woke up`);
      assert.equal(mine.dipped20.count, theirs.dippedN, `${label} dipped n`);
      if (theirs.recoveredShare != null) near(mine.recovered.share, theirs.recoveredShare, `${label} recovered`);
      near(mine.peakMedian, theirs.bestMed, `${label} peak median`);
    };
    check(a.horizons[8].stats, s.sleep8_7d, "8h 7d");
    check(a.horizons[4].stats, s.work4_7d, "4h 7d");
    check(windowStats(windows(candles(name), 8)), s.sleep8_all, "8h all");
    check(windowStats(windows(candles(name), 24)), s.day24_all, "24h all");
  });
}

test("the hook, as published: -10% wakes 80.0% of QEPE sleeps, 4.3% of SOL", () => {
  const q = analyze(candles("QEPE")), sol = analyze(candles("SOL-control"));
  assert.equal(q.horizons[8].stats.n, 30);
  assert.equal(pct(q.horizons[8].stats.dipMedian, 1), -37.8);
  assert.equal(pct(q.horizons[8].stats.genericAlert.share, 1), 80.0);
  assert.equal(pct(sol.horizons[8].stats.genericAlert.share, 1), 4.3);
  assert.equal(pct(sol.horizons[8].stats.dipMedian, 1), -1.7);
  assert.equal(pct(analyze(candles("TWO")).horizons[8].stats.recovered.share, 1), 42.9);
  assert.equal(pct(q.horizons[8].stats.recovered.share, 1), 4.3);
  assert.equal(analyze(candles("UEI")).horizons[8].stats.recovered.count, 0);
  // -50% still woke 23.3% of QEPE sleeps (spike wake-rate script)
  assert.equal(pct(wakeRate(q.horizons[8].windows, 0.50).share, 1), 23.3);
  assert.equal(q.confidence.level, "young");
  assert.equal(q.youngerThan7d, true);
  assert.equal(q.deadHours7d, 0, "a 37-hour coin has 37 hours of life, not 131 dead hours");
});

test("DJT: 11 of 336 wicks anomalous, counted and never used", () => {
  const a = analyze(candles("DJT"));
  assert.equal(a.anomalous.count, 11);
  assert.equal(a.anomalous.of, 336);
  assert.ok(a.anomalous.worst.low < 0.001 && a.anomalous.worst.open > 3,
    "the $3.34 stock that printed $0.00014858");
  // The close path stays sane where a low-based product would say -100%.
  assert.ok(a.horizons[8].stats.dipWorst > -0.20, `worst close dip ${a.horizons[8].stats.dipWorst}`);
});

test("OpiumBird: dead hours are holes, not compressed away", () => {
  const a = analyze(candles("OpiumBird"));
  assert.equal(a.deadHours7d, 30);            // spike: 30 of the last 168 hours never traded
  assert.equal(a.missingHours, 94);
  assert.ok(a.horizons[8].stats.incompleteWindows > 0);
  const holey = a.horizons[8].windows.find((w) => w.candles < w.expectedCandles);
  assert.ok(holey.path.length === holey.candles + 1, "path has real points only");
  assert.ok(holey.path.every((p) => p.offsetHours >= 0 && p.offsetHours <= 8));
});

test("1-hour horizon walks 15-minute closes, starting on the hour", () => {
  const min15 = normaliseCandles(fix("ohlcv-min15-Punch.json").data.attributes.ohlcv_list);
  const a = analyze(candles("Punch"), min15);
  assert.equal(a.horizons[1].candleMinutes, 15);
  assert.ok(a.horizons[1].stats.n > 100);
  assert.ok(a.horizons[1].windows.every((w) => w.startTs % 3600 === 0 && w.expectedCandles === 4));
  // Without 15-minute data the horizon is refused, not faked from hourly closes.
  assert.equal(analyze(candles("Punch")).horizons[1].stats, null);
});

test("QEPE pool selection: base only, WBTC quote verified, traders decide", () => {
  const j = fix("token-pools-QEPE.json");
  const mint = "A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL";
  const pools = j.data.map((p) => parsePool(p, j.included));
  const sel = selectMainPool(pools, mint);
  assert.equal(sel.main.address, "ctAdHpqLb6XFdKMjhKHRnv28uP6pe3f66ABUDv7CKhG");
  assert.equal(sel.main.quote.symbol, "WBTC", "not SOL — the quote is read, never assumed");
  assert.equal(sel.main.uniqueTraders24h, 6146);
  assert.ok(sel.poolsWithMintAsQuote > 0, "QEPE really is other pairs' quote in this fixture");
  assert.equal(sel.poolsSeen, 20);
});

// ---- calibration ----
test("suggested line: mechanical, at most 1 sleep in 10, reason printed", () => {
  for (const name of ["QEPE", "TWO", "SOL-control", "mihao", "Poppy"]) {
    const a = analyze(candles(name));
    const s = a.suggested;
    assert.equal(s.refused, false, name);
    assert.ok(Number.isInteger(s.thresholdPct) && s.thresholdPct <= -RULES.suggestedFloorPct, name);
    assert.ok(s.wakes <= Math.floor(0.10 * s.n) || s.floored || s.capped,
      `${name}: wakes ${s.wakes} of ${s.n}`);
    // One percent shallower would break the rule (unless floored/capped).
    if (!s.floored && !s.capped)
      assert.ok(wakeRate(a.horizons[8].windows, (-s.thresholdPct - 1) / 100).wakes > Math.floor(0.10 * s.n), name);
    assert.match(s.reason, /not a prediction/);
  }
  const q = analyze(candles("QEPE")).suggested, sol = analyze(candles("SOL-control")).suggested;
  assert.ok(q.thresholdPct < -40 && sol.thresholdPct > -10,
    `the whole product in one assert: QEPE ${q.thresholdPct}% vs SOL ${sol.thresholdPct}%`);
});

test("wake curve is monotone and counts, not vibes", () => {
  const a = analyze(candles("QEPE"));
  const c = wakeCurve(a.horizons[8].windows);
  assert.equal(c.length, 95);
  for (let i = 1; i < c.length; i++) assert.ok(c[i].wakes <= c[i - 1].wakes);
  assert.equal(c.find((x) => x.thresholdPct === -10).wakes, 24); // 80.0% of 30
});

test("replays are real nights chosen by rule, crossings counted in episodes", () => {
  const a = analyze(candles("QEPE"));
  const { typical, worst, latest } = a.replays;
  assert.equal(worst.dip, a.horizons[8].stats.dipWorst);
  assert.equal(latest.startTs, a.horizons[8].windows.at(-1).startTs);
  assert.ok(Math.abs(typical.dip - a.horizons[8].stats.dipMedian) < 0.05);
  for (const r of [typical, worst, latest]) {
    assert.equal(r.path[0].change, 0);
    assert.equal(Math.min(...r.path.slice(1).map((p) => p.change)), r.dip);
  }
  // The fixture's typical night is the product in one line: the generic -10%
  // alert fires twice, the calibrated line stays silent. The latest night
  // ended +36.5% and neither fired — replays are chosen by rule, not drama.
  assert.equal(typical.generic.episodes, 2);
  assert.equal(typical.calibrated.episodes, 0);
  assert.equal(latest.generic.episodes, 0);
  assert.ok(latest.end > 0.3);
  // Episodes, not points: down, back up, down again = two wake-ups.
  const path = [0, -0.12, -0.15, -0.02, -0.11, -0.03].map((change, i) =>
    ({ offsetHours: i, ts: 1_700_000_000 + i * 3600, change }));
  const c = crossings(path, 0.10);
  assert.equal(c.episodes, 2); assert.equal(c.firstOffsetHours, 1); assert.equal(c.endedBelow, false);
});

test("verdict hash: stable, data-bound, recomputable from the printed input", async () => {
  const a = analyze(candles("QEPE"));
  const args = { mint: "A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL",
    pool: "ctAdHpqLb6XFdKMjhKHRnv28uP6pe3f66ABUDv7CKhG", lastCandleTs: a.lastTs, sleeps8: a.horizons[8].windows };
  const h1 = verdictHash(args), h2 = verdictHash(args);
  assert.equal(h1.sha256, h2.sha256);
  const { createHash } = await import("node:crypto");
  assert.equal(createHash("sha256").update(h1.input).digest("hex"), h1.sha256);
  const moved = verdictHash({ ...args, sleeps8: args.sleeps8.slice(1) });
  assert.notEqual(moved.sha256, h1.sha256);
});

// ---- synthetic edges ----
const T0 = 1_796_000_000 - (1_796_000_000 % 3600);
const series = (closes, { start = T0, skip = new Set() } = {}) => closes
  .map((close, i) => ({ ts: start + i * 3600, open: i ? closes[i - 1] : close,
    high: Math.max(close, i ? closes[i - 1] : close), low: Math.min(close, i ? closes[i - 1] : close),
    close, volume: 1 }))
  .filter((c, i) => !skip.has(i));

test("flat coin: no dip, floored line, no invented drama", () => {
  const a = analyze(series(Array(200).fill(1)));
  assert.equal(a.horizons[8].stats.dipMedian, 0);
  assert.equal(a.horizons[8].stats.genericAlert.wakes, 0);
  assert.equal(a.suggested.thresholdPct, -RULES.suggestedFloorPct);
  assert.equal(a.suggested.floored, true);
  assert.equal(a.horizons[8].stats.recovered, null);
});

test("37-hour coin and younger: confidence labels and graceful refusal", () => {
  const young = analyze(series(Array.from({ length: 37 }, (_, i) => 1 - i * 0.01)));
  assert.equal(young.horizons[8].stats.n, 30);
  assert.equal(young.confidence.level, "young");
  const baby = analyze(series(Array.from({ length: 12 }, (_, i) => 1 - i * 0.02)));
  assert.equal(baby.horizons[8].stats.n, 5);
  assert.equal(baby.suggested.refused, true);
  assert.equal(baby.suggested.thresholdPct, null);
  assert.match(baby.suggested.reason, /Too few to calibrate/);
  assert.ok(baby.replays.typical, "what exists is still shown");
  assert.equal(baby.replays.typical.calibrated, null);
  const newborn = analyze(series([1, 0.9, 0.8]));
  assert.equal(newborn.horizons[8].stats, null);
  assert.equal(newborn.replays, null);
  assert.equal(newborn.confidence.level, "none");
  assert.equal(analyze([]), null);
});

test("dead hours synthetic: window complete in time, holes stay holes", () => {
  const a = analyze(series(Array(200).fill(1), { skip: new Set([100, 101, 102]) }));
  assert.equal(a.missingHours, 3);
  assert.ok(a.horizons[8].windows.some((w) => w.candles === 5 && w.expectedCandles === 8));
  assert.ok(a.horizons[8].windows.every((w) => w.path.at(-1).offsetHours <= 8));
});

test("anomalous wick synthetic: exactly the printed definition", () => {
  const c = series(Array(50).fill(10));
  c[10] = { ...c[10], low: 0.0001 };
  c[20] = { ...c[20], high: 25 };
  c[30] = { ...c[30], low: 6, high: 15 };          // ugly but not anomalous
  const w = anomalousWicks(c);
  assert.equal(w.count, 2);
  assert.equal(analyze(c).horizons[8].stats.dipWorst, 0, "wicks never reach the dip");
});

test("quote-only mint: no main pool, and the counts say why", () => {
  const j = fix("token-pools-QEPE.json");
  const pools = j.data.map((p) => parsePool(p, j.included));
  const quoteOnly = pools.find((p) => p.quote.mint && !pools.some((x) => x.base.mint === p.quote.mint));
  const sel = selectMainPool(pools, quoteOnly.quote.mint);
  assert.equal(sel.main, null);
  assert.ok(sel.poolsWithMintAsQuote > 0);
});

test("mint validation: base58 and 32 bytes, tickers refused", () => {
  assert.ok(isSolanaAddress("A5uLjxNRJEJeR7gUGYGJJePXkFC6Wijq7neJnh3s5AaL"));
  assert.ok(isSolanaAddress("So11111111111111111111111111111111111111112"));
  assert.ok(isSolanaAddress("11111111111111111111111111111111"));
  assert.equal(isSolanaAddress("QEPE"), false);
  assert.equal(isSolanaAddress("0OIl" + "1".repeat(36)), false);       // not base58
  assert.equal(isSolanaAddress("z".repeat(44)), false);                  // base58, wrong length in bytes
  assert.equal(isSolanaAddress(""), false);
  assert.equal(isSolanaAddress(null), false);
});

test("example name screen is blunt and only for examples", () => {
  assert.ok(nameIsShowable("QEPE", "Quantum Pepe"));
  assert.equal(nameIsShowable("X".repeat(20), "Long"), false);
  assert.equal(nameIsShowable("MOON", "a name with fuck in it"), false);
});

test("assetlinks: empty until a real fingerprint exists, correct when set", () => {
  const before = process.env.OVERNIGHT_ANDROID_CERT_SHA256;
  delete process.env.OVERNIGHT_ANDROID_CERT_SHA256;
  assert.deepEqual(assetLinks(), [], "never a faked fingerprint");
  process.env.OVERNIGHT_ANDROID_CERT_SHA256 = "ab".repeat(32);
  const [link] = assetLinks();
  assert.equal(link.target.package_name, PACKAGE);
  assert.match(link.target.sha256_cert_fingerprints[0], /^([0-9A-F]{2}:){31}[0-9A-F]{2}$/);
  process.env.OVERNIGHT_ANDROID_CERT_SHA256 = "not-a-fingerprint";
  assert.deepEqual(assetLinks(), []);
  if (before) process.env.OVERNIGHT_ANDROID_CERT_SHA256 = before;
  else delete process.env.OVERNIGHT_ANDROID_CERT_SHA256;
});

test("suggested threshold refuses below the minimum, whatever the dips", () => {
  assert.equal(suggestedThreshold([]).refused, true);
  const w = windows(series(Array.from({ length: 16 }, (_, i) => 1 - i * 0.05)), 8);
  assert.ok(w.length < 10 && suggestedThreshold(w).refused);
});
