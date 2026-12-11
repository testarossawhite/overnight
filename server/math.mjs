// Overnight sleep mathematics — pure, dependency-free, no network, no key.
// Everything the phone shows is computed here, once, and unit-tested against
// dated real fixtures (test-fixtures/, captured 2026-12-11) plus synthetic
// edge cases. Fractions in here (-0.378); the API layer serialises percent.
//
// The method, and why it is shaped this way (measured 2026-12-11, not assumed):
//
//  * The path is HOURLY CLOSES, never raw candle lows. Thin Solana pools
//    print anomalous wicks — a ~$3.34 tokenised stock printed a low of
//    $0.00014858 in one hour (11 of its 336 candles are anomalous). A product
//    built on lows would tell you a third of sleeps touched -100%. The close
//    path is "the price you would have seen checking every hour". Anomalous
//    wicks are counted and printed, never used. The cost is stated too: the
//    close path can miss a deeper move inside the hour.
//  * A "sleep" is a complete time window (1/4/8/24 h) starting at a candle
//    open, every hour. Windows OVERLAP, so n is sleeps that happened, not
//    independent nights, and every number carries its n. Windows are
//    time-based: an hour with no candle (the pool did not trade) stays a
//    hole, it is not silently compressed away.
//  * Dip = lowest close in the window vs the open you went to sleep at.
//    End = last close vs that open. Recovered = dipped at least 20% and was
//    back above -5% by the end. Trend is included on purpose — that is what
//    the person who slept actually experienced — so the language stays
//    descriptive: no forecast, no probability for tonight, no 0-100 score.
//  * The 1-hour horizon uses 15-minute closes (one hourly close is not a
//    path), still starting on the hour, so all horizons start the same way.
//  * Quantiles: sorted[floor(p*n)] clamped — the same definition the
//    2026-12-11 spike published its numbers with, kept so the fixtures
//    reproduce exactly rather than approximately.
import { createHash } from "node:crypto";

export const RULES = {
  horizonsHours: [1, 4, 8, 24],
  primaryHorizonHours: 8,
  primaryPeriodHours: 168,          // last 7 days, or the coin's whole life if younger
  dipLine: -0.20,                   // "dipped hard"
  recoveredLine: -0.05,             // "back above -5% by morning"
  genericThreshold: -0.10,          // the alert everyone else ships
  anomalousWickFactor: 2,           // low < min(o,c)/2 or high > max(o,c)*2
  minSleepsToCalibrate: 10,         // below this we show what exists and refuse a threshold
  suggestedWakeShare: 0.10,         // "not normal for this coin" = deeper than 9 of 10 sleeps
  suggestedFloorPct: 3,             // never suggest a line inside ordinary noise
  suggestedCeilingPct: 90,
  wakeCurvePct: [1, 95],            // slider curve, whole percent
};

export const quantile = (a, p) => {
  if (!a.length) return null;
  const s = [...a].sort((x, y) => x - y);
  return s[Math.min(s.length - 1, Math.floor(p * s.length))];
};
export const iso = (ts) => new Date(ts * 1000).toISOString();
export const pct = (x, d = 2) => (x == null || !isFinite(x) ? null : +(x * 100).toFixed(d));

// CoinGecko ohlcv_list rows: [ts, open, high, low, close, volume], newest
// first. Normalise once: ascending, finite, positive open/close, deduped.
export function normaliseCandles(list) {
  const byTs = new Map();
  for (const r of list ?? []) {
    if (!Array.isArray(r) || r.length < 5) continue;
    const [ts, open, high, low, close, volume] = r.map(Number);
    if (![ts, open, high, low, close].every(isFinite) || open <= 0 || close <= 0) continue;
    byTs.set(ts, { ts, open, high, low, close, volume: isFinite(volume) ? volume : 0 });
  }
  return [...byTs.values()].sort((a, b) => a.ts - b.ts);
}

export function anomalousWicks(candles) {
  const f = RULES.anomalousWickFactor;
  const bad = candles.filter((c) =>
    c.low < Math.min(c.open, c.close) / f || c.high > Math.max(c.open, c.close) * f);
  // The single worst print, for the method screen: a real candle, dated.
  let worst = null;
  for (const c of bad) {
    const ratio = Math.max(Math.min(c.open, c.close) / Math.max(c.low, 1e-18),
      c.high / Math.max(c.open, c.close));
    if (!worst || ratio > worst.ratio) worst = { ...c, ratio };
  }
  return { count: bad.length, of: candles.length, worst };
}

// Complete time windows. `candleSec` is the candle width, starts must land on
// `startStepSec` (the hour). A window whose end is past the last candle's end
// is not a sleep that happened yet, so it does not exist here.
export function windows(candles, horizonHours, { since = 0, candleSec = 3600, startStepSec = 3600 } = {}) {
  if (!candles.length) return [];
  const last = candles[candles.length - 1].ts;
  const span = horizonHours * 3600;
  const out = [];
  for (const s of candles) {
    if (s.ts < since || s.ts % startStepSec !== 0) continue;
    const end = s.ts + span;
    if (end > last + candleSec) continue;
    const w = candles.filter((x) => x.ts >= s.ts && x.ts < end);
    if (!w.length || s.open <= 0) continue;
    const closes = w.map((x) => x.close / s.open - 1);
    out.push({
      startTs: s.ts,
      startPrice: s.open,
      dip: Math.min(...closes),
      peak: Math.max(...closes),
      end: closes[closes.length - 1],
      candles: w.length,
      expectedCandles: span / candleSec,
      // The honest staircase: 0 at lights-out, then each close that exists.
      // Dead hours are absent points with real offsets, never interpolated.
      path: [{ offsetHours: 0, ts: s.ts, change: 0 },
        ...w.map((x) => ({ offsetHours: (x.ts + candleSec - s.ts) / 3600, ts: x.ts + candleSec, change: x.close / s.open - 1 }))],
    });
  }
  return out;
}

export function windowStats(w) {
  if (!w.length) return null;
  const dips = w.map((x) => x.dip), ends = w.map((x) => x.end);
  const dipped = w.filter((x) => x.dip <= RULES.dipLine);
  const share = (k) => k / w.length;
  return {
    n: w.length,
    dipMedian: quantile(dips, 0.5),
    dipP10: quantile(dips, 0.1),          // a bad night: 1 sleep in 10 was deeper
    dipP90: quantile(dips, 0.9),
    dipWorst: Math.min(...dips),
    peakMedian: quantile(w.map((x) => x.peak), 0.5),
    endMedian: quantile(ends, 0.5),
    dipped20: { count: dipped.length, share: share(dipped.length) },
    dipped30: { count: dips.filter((d) => d <= -0.30).length, share: share(dips.filter((d) => d <= -0.30).length) },
    dipped50: { count: dips.filter((d) => d <= -0.50).length, share: share(dips.filter((d) => d <= -0.50).length) },
    wokeDown20: { count: ends.filter((e) => e <= -0.20).length, share: share(ends.filter((e) => e <= -0.20).length) },
    wokeUp20: { count: ends.filter((e) => e >= 0.20).length, share: share(ends.filter((e) => e >= 0.20).length) },
    recovered: dipped.length
      ? { count: dipped.filter((x) => x.end > RULES.recoveredLine).length, of: dipped.length,
          share: dipped.filter((x) => x.end > RULES.recoveredLine).length / dipped.length }
      : null,
    genericAlert: wakeRate(w, -RULES.genericThreshold),
    incompleteWindows: w.filter((x) => x.candles < x.expectedCandles).length,
  };
}

// How many of these sleeps a line at -depth would have woken you on.
// Depth is a positive fraction (0.10 = "wake me below -10%").
export function wakeRate(w, depth) {
  const wakes = w.filter((x) => x.dip <= -depth).length;
  return { threshold: -depth, wakes, n: w.length, share: w.length ? wakes / w.length : null };
}

// The slider's whole curve, computed once server-side: whole percent, so the
// phone never has to guess or recompute a statistic.
export function wakeCurve(w) {
  const [lo, hi] = RULES.wakeCurvePct;
  const out = [];
  for (let p = lo; p <= hi; p++) {
    const r = wakeRate(w, p / 100);
    out.push({ thresholdPct: -p, wakes: r.wakes, n: r.n, sharePct: pct(r.share, 1) });
  }
  return out;
}

// The calibrated line we suggest, mechanically: the shallowest whole-percent
// threshold that would have woken you on at most 1 sleep in 10 — deeper than
// what is normal FOR THIS COIN — floored at 3% so a flat coin never gets a
// line inside its own noise, capped at 90%. Refused, with the reason printed,
// when too few sleeps have ever happened to calibrate anything.
export function suggestedThreshold(w) {
  const n = w.length;
  if (n < RULES.minSleepsToCalibrate) {
    return { thresholdPct: null, refused: true,
      reason: `Only ${n} complete 8-hour sleep${n === 1 ? "" : "s"} ${n === 1 ? "has" : "have"} ever happened in this coin. Too few to calibrate a line — here is what exists, and no threshold is invented.` };
  }
  const dips = w.map((x) => x.dip).sort((a, b) => a - b); // deepest first
  const allowed = Math.floor(RULES.suggestedWakeShare * n);
  // Smallest whole percent strictly deeper than the (allowed+1)-th deepest dip.
  let depthPct = Math.floor(-dips[Math.min(allowed, n - 1)] * 100) + 1;
  const floored = depthPct < RULES.suggestedFloorPct;
  const capped = depthPct > RULES.suggestedCeilingPct;
  depthPct = Math.min(RULES.suggestedCeilingPct, Math.max(RULES.suggestedFloorPct, depthPct));
  const r = wakeRate(w, depthPct / 100);
  return {
    thresholdPct: -depthPct, refused: false, floored, capped,
    wakes: r.wakes, n, sharePct: pct(r.share, 1),
    reason: `The shallowest whole-percent line that would have woken you on at most 1 of every 10 of these ${n} sleeps` +
      (floored ? `, floored at -${RULES.suggestedFloorPct}% so the line never sits inside ordinary noise` : "") +
      (capped ? `, capped at -${RULES.suggestedCeilingPct}%` : "") +
      `. On the sleeps that happened it wakes ${r.wakes} of ${n}. It is a description of this coin's own history, not a prediction for tonight.`,
  };
}

// How much history is actually behind a number. Printed next to every verdict.
export function confidence(n, spanHours) {
  if (n === 0) return { level: "none", label: "No complete sleep has happened in this pool yet." };
  if (n < RULES.minSleepsToCalibrate)
    return { level: "too-few", label: `Only ${n} sleeps have ever happened here. Too few to calibrate.` };
  if (n < 40)
    return { level: "young", label: `A young coin: ${n} overlapping sleeps over ${Math.round(spanHours)} hours. The regime can change overnight.` };
  if (n < 100)
    return { level: "limited", label: `${n} overlapping sleeps. Real, but a short history.` };
  return { level: "established", label: `${n} overlapping sleeps in the last 7 days.` };
}

// Crossings of one line during one real sleep: episodes below the line, so a
// replay can say "the -10% alert fired twice" and mean it mechanically.
export function crossings(path, depth) {
  let episodes = 0, below = false, first = null;
  for (const p of path.slice(1)) {              // closes only; lights-out is 0
    const isBelow = p.change <= -depth;
    if (isBelow && !below) { episodes++; first ??= p; }
    below = isBelow;
  }
  return { episodes, firstOffsetHours: first?.offsetHours ?? null, firstTs: first?.ts ?? null,
    endedBelow: below };
}

// Three real nights, chosen by rule and labelled with the rule — never by
// looking for the most dramatic chart.
export function pickReplays(w, calibratedDepth) {
  if (!w.length) return null;
  const med = quantile(w.map((x) => x.dip), 0.5);
  const latest = (a, b) => (b.startTs > a.startTs ? b : a);
  const typical = w.reduce((best, x) => {
    const d = Math.abs(x.dip - med), bd = Math.abs(best.dip - med);
    return d < bd ? x : d === bd ? latest(best, x) : best;
  });
  const worst = w.reduce((best, x) => (x.dip < best.dip ? x : x.dip === best.dip ? latest(best, x) : best));
  const last = w[w.length - 1];
  const dress = (x, rule) => ({
    rule, startTs: x.startTs, dip: x.dip, peak: x.peak, end: x.end,
    candles: x.candles, expectedCandles: x.expectedCandles, path: x.path,
    generic: crossings(x.path, -RULES.genericThreshold),
    calibrated: calibratedDepth == null ? null : crossings(x.path, calibratedDepth),
    deeperThan: w.filter((y) => y.dip < x.dip).length, n: w.length,
  });
  return {
    typical: dress(typical, "The sleep whose dip is closest to the median dip (latest one on a tie)."),
    worst: dress(worst, "The deepest dip in the period (latest one on a tie)."),
    latest: dress(last, "The most recent complete 8-hour sleep."),
  };
}

// Stable verdict fingerprint for the signed night pact: the phone signs a
// message containing this hash, so "the numbers I decided on" can be checked
// later against the numbers that were actually served. The exact input string
// is returned too — a hash nobody can recompute is decoration.
export function verdictHash({ mint, pool, lastCandleTs, sleeps8 }) {
  const input = ["overnight-verdict-v1", mint, pool, iso(lastCandleTs),
    `n8=${sleeps8.length}`,
    sleeps8.map((s) => `${s.startTs}:${s.dip.toFixed(6)}:${s.end.toFixed(6)}`).join(","),
  ].join("|");
  return { sha256: createHash("sha256").update(input).digest("hex"), input };
}

// One pool's candles in, everything the screens need out.
export function analyze(hourly, min15 = []) {
  if (!hourly.length) return null;
  const first = hourly[0].ts, last = hourly[hourly.length - 1].ts;
  const spanHours = (last - first) / 3600 + 1;
  const since7d = last - RULES.primaryPeriodHours * 3600;
  const c7 = hourly.filter((x) => x.ts > since7d);

  const rets = [];
  for (let i = 1; i < c7.length; i++)
    if (c7[i].ts - c7[i - 1].ts === 3600) rets.push(c7[i].close / c7[i - 1].close - 1);
  const abs = rets.map(Math.abs);

  const horizons = {};
  for (const h of RULES.horizonsHours) {
    if (h === 1 && min15.length) {
      const l15 = min15[min15.length - 1].ts;
      const w = windows(min15, 1, { since: l15 - RULES.primaryPeriodHours * 3600, candleSec: 900 });
      horizons[h] = { windows: w, stats: windowStats(w), candleMinutes: 15,
        note: "15-minute closes, starting on the hour. One hourly close is not a path." };
    } else if (h === 1) {
      horizons[h] = { windows: [], stats: null, candleMinutes: 15,
        note: "15-minute candles were not available for this pool, so the 1-hour horizon is not invented from hourly closes." };
    } else {
      const w = windows(hourly, h, { since: since7d });
      horizons[h] = { windows: w, stats: windowStats(w), candleMinutes: 60, note: null };
    }
  }
  // Whole fetched history beside the last 7 days, because a coin can be calm
  // this week and have a cliff just behind it. Only when it says more.
  const all8 = windows(hourly, 8);
  const sleeps8 = horizons[8].windows;
  const suggested = suggestedThreshold(sleeps8);

  return {
    candles: hourly.length,
    firstTs: first, lastTs: last, spanHours,
    missingHours: spanHours - hourly.length,
    // Dead = hours the pool existed and did not trade. A 40-hour-old coin
    // does not have 128 dead hours; it has 40 hours of life.
    deadHours7d: (last - Math.max(first, last - (RULES.primaryPeriodHours - 1) * 3600)) / 3600 + 1 - c7.length,
    candles7d: c7.length,
    anomalous: anomalousWicks(hourly),
    normalHour: { p50: quantile(abs, 0.5), p90: quantile(abs, 0.9), n: rets.length },
    lastClose: hourly[hourly.length - 1].close,
    horizons,
    history8: all8.length > sleeps8.length ? { windows: all8, stats: windowStats(all8) } : null,
    suggested,
    replays: pickReplays(sleeps8, suggested.thresholdPct == null ? null : -suggested.thresholdPct / 100),
    confidence: confidence(sleeps8.length, spanHours),
    youngerThan7d: spanHours < RULES.primaryPeriodHours,
  };
}
