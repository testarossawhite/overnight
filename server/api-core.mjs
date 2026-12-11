// Overnight backend core — shared by the local Node server (server.mjs) and
// the Vercel serverless function (api/[...path].js), so the phone talks to
// exactly the code the tests ran. Zero dependencies, Node >= 20.
//
// Why a backend at all: the CoinGecko key must never be in the APK. This is
// deliberately NOT a proxy. Four narrow questions exist — check one mint,
// today's live examples, the current price of a pool the night guard is
// watching, and health — and nothing else is reachable through it. All the
// sleep mathematics runs here (math.mjs) so there is one tested copy of it,
// and the phone receives a verdict, not 336 candles and a homework assignment.
//
// Honest plumbing: every response prints when the data was fetched, how many
// upstream calls it cost, what was covered and what was not. A CoinGecko 429
// is a hard stop, passed through as a 429 — never retried in a loop, never
// papered over with stale numbers dressed as fresh (the phone keeps its last
// verdict and prints its age instead). No ticker search: a ticker is not a
// token, and resolving one is a different product. A mint goes in.
import { AsyncLocalStorage } from "node:async_hooks";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import {
  RULES, analyze, normaliseCandles, wakeCurve, verdictHash, iso, pct,
} from "./math.mjs";

const ROOT = fileURLToPath(new URL(".", import.meta.url));
const CG_BASE = "https://pro-api.coingecko.com/api/v3";
const TTL = { check: 10 * 60_000, examples: 15 * 60_000, price: 60_000, control: 30 * 60_000 };
const MAX_IN_FLIGHT = 6;
export const PACKAGE = "com.testarossa.overnight";
// SOL/USDC control pool, verified live 2026-12-11 (base So111...112, quote
// USDC, 12,403 unique traders that day). Pinned so the comparison line costs
// one cached call; if the pool ever dies the control is null, never faked.
export const SOL_CONTROL_POOL = "HTvjzsfX3yU6BUodCjZ5vZkUrAxMDTrBs3CJaq43ashR";
export const WRAPPED_SOL = "So11111111111111111111111111111111111111112";
const ATTRIBUTION = "Data by CoinGecko. Sleep distributions, thresholds and replays are Overnight's own arithmetic over CoinGecko candles, not a CoinGecko field.";

for (const p of [join(ROOT, ".env"), join(ROOT, "..", ".env"), join(ROOT, "..", "..", ".env")]) {
  try { process.loadEnvFile(p); } catch { /* no .env there — fine */ }
}
const apiKey = () => process.env.COINGECKO_API_KEY?.trim() || null;
export const hasApiKey = () => Boolean(apiKey());

// ---------- mint validation: real base58, really 32 bytes ----------
const B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
export function isSolanaAddress(s) {
  if (typeof s !== "string" || s.length < 32 || s.length > 44) return false;
  let n = 0n;
  for (const ch of s) {
    const i = B58.indexOf(ch);
    if (i < 0) return false;
    n = n * 58n + BigInt(i);
  }
  const leadingOnes = s.length - s.replace(/^1+/, "").length;
  const bytes = n === 0n ? 0 : Math.ceil(n.toString(16).length / 2);
  return leadingOnes + bytes === 32;
}

// ---------- CoinGecko, bounded and counted ----------
const meter = new AsyncLocalStorage();
let inFlight = 0;
const waiters = [];
async function slot() { if (inFlight >= MAX_IN_FLIGHT) await new Promise((r) => waiters.push(r)); inFlight++; }
function release() { inFlight--; waiters.shift()?.(); }

async function cgJson(path, { allow404 = false } = {}) {
  const key = apiKey();
  if (!key) { const e = new Error("COINGECKO_API_KEY is not set on the server."); e.code = "NO_API_KEY"; e.status = 503; throw e; }
  await slot();
  try {
    let res;
    for (let attempt = 0; ; attempt++) {           // socket drops only; HTTP answers are final
      try {
        const m = meter.getStore();
        if (m) { m.calls++; m.endpoints.push(path.split("?")[0]
          .replace(/\/tokens\/[^/]+\/pools/, "/tokens/{mint}/pools")
          .replace(/\/pools\/[^/]+\/ohlcv\//, "/pools/{pool}/ohlcv/")
          .replace(/\/pools\/(?!megafilter)[^/]+$/, "/pools/{pool}")); }
        res = await fetch(CG_BASE + path, {
          headers: { "x-cg-pro-api-key": key, accept: "application/json" },
          signal: AbortSignal.timeout(25_000),
        });
        break;
      } catch (e) { if (attempt >= 2) throw e; await new Promise((r) => setTimeout(r, 500 * (attempt + 1))); }
    }
    if (res.status === 429) {
      const e = new Error("CoinGecko rate limit hit (HTTP 429). Overnight stops calling rather than hammering — the phone should show its stored verdict and its age, and try again in a minute.");
      e.code = "RATE_LIMITED"; e.status = 429; throw e;
    }
    if (res.status === 404 && allow404) return null;
    const json = await res.json().catch(() => null);
    if (!res.ok || !json) {
      const e = new Error(`CoinGecko API error (HTTP ${res.status}) for ${path.split("?")[0].replace(/\/[1-9A-HJ-NP-Za-km-z]{32,44}/g, "/{address}")}`);
      e.code = "UPSTREAM"; e.status = 502; throw e;
    }
    return json;
  } finally { release(); }
}

const cache = new Map();
const pending = new Map();
async function cached(key, ttl, build) {
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < ttl)
    return { value: hit.value, hit: true, ageSeconds: Math.round((Date.now() - hit.at) / 1000), ttlSeconds: ttl / 1000 };
  if (!pending.has(key)) {
    pending.set(key, build().then((value) => {
      cache.set(key, { at: Date.now(), value });
      if (cache.size > 400) cache.delete(cache.keys().next().value);
      return value;
    }).finally(() => pending.delete(key)));
  }
  return { value: await pending.get(key), hit: false, ageSeconds: 0, ttlSeconds: ttl / 1000 };
}
export const clearCache = () => cache.clear();

// ---------- pool parsing and selection (pure, fixture-tested) ----------
const num = (v) => (v == null || v === "" ? null : Number(v));
export function parsePool(p, included = []) {
  const a = p.attributes ?? {}, rel = p.relationships ?? {};
  const inc = (id) => included.find((x) => x.id === id);
  const baseId = rel.base_token?.data?.id ?? null, quoteId = rel.quote_token?.data?.id ?? null;
  const tok = (id) => { const t = inc(id)?.attributes; return t
    ? { mint: t.address, name: t.name ?? null, symbol: t.symbol ?? null, imageUrl: t.image_url ?? null }
    : { mint: id?.replace(/^solana_/, "") ?? null, name: null, symbol: null, imageUrl: null }; };
  return {
    address: a.address, name: a.name ?? null,
    dex: rel.dex?.data?.id ?? null, dexName: inc(rel.dex?.data?.id)?.attributes?.name ?? null,
    base: tok(baseId), quote: tok(quoteId),
    createdAtUtc: a.pool_created_at ?? null,
    reserveUsdReported: num(a.reserve_in_usd),
    volume24hUsd: num(a.volume_usd?.h24),
    uniqueTraders24h: a.transactions?.h24?.unique_traders ?? null,
    transactions24h: a.transactions?.h24 ?? null,
    priceUsd: num(a.base_token_price_usd),
    change1hPct: num(a.price_change_percentage?.h1),
    change24hPct: num(a.price_change_percentage?.h24),
  };
}

// The main pool is where the humans are: mint as BASE (the same mint shows up
// as somebody else's quote in junk pairs — measured on QEPE, 2026-12-11),
// most unique traders in 24 h, volume as the tiebreak. Reserve is a reported
// claim and is printed as one; it never decides anything here.
export function selectMainPool(pools, mint) {
  const asBase = pools.filter((p) => p.base.mint === mint);
  const asQuote = pools.filter((p) => p.quote.mint === mint);
  const main = [...asBase].sort((a, b) =>
    (b.uniqueTraders24h ?? 0) - (a.uniqueTraders24h ?? 0) ||
    (b.volume24hUsd ?? 0) - (a.volume24hUsd ?? 0))[0] ?? null;
  return { main, poolsSeen: pools.length, poolsWithMintAsBase: asBase.length, poolsWithMintAsQuote: asQuote.length };
}

// Live examples are found by rule every 15 minutes, never pinned — a pinned
// memecoin is a corpse by the time a judge opens the app. The name screen is
// small and blunt on purpose: examples end up in screenshots and video.
const BLOCKED = ["nigg", "fagg", "rape", "porn", "cock", "pussy", "dick", "shit", "fuck", "cunt", "hitler", "nazi", "pedo", "retard", "slut", "whore", "penis", "vagina", "boob", "cum", "sex"];
export function nameIsShowable(symbol, name) {
  if (!symbol || symbol.length > 14) return false;
  const s = `${symbol} ${name ?? ""}`.toLowerCase().replace(/[^a-z]/g, "");
  return !BLOCKED.some((b) => s.includes(b));
}
export function credibleFresh(pools) {
  const repetition = (p) => { const t = p.transactions24h; return t
    ? Math.max(t.buys / Math.max(1, t.buyers), t.sells / Math.max(1, t.sellers)) : 999; };
  const seen = new Set();
  return pools
    .filter((p) => (p.uniqueTraders24h ?? 0) >= 400 && repetition(p) < 15 &&
      !["SOL", "USDC", "USDT", "WBTC"].includes(p.base.symbol) &&
      nameIsShowable(p.base.symbol, p.base.name) && isSolanaAddress(p.base.mint ?? ""))
    .sort((a, b) => (b.uniqueTraders24h ?? 0) - (a.uniqueTraders24h ?? 0))
    .filter((p) => !seen.has(p.base.mint) && seen.add(p.base.mint));
}

// ---------- serialisation: percent, counts beside every share ----------
const countShare = (x) => x == null ? null
  : { count: x.count, ...(x.of != null ? { of: x.of } : {}), sharePct: pct(x.share, 1) };
function statsOut(s) {
  if (!s) return null;
  return {
    n: s.n,
    dipMedianPct: pct(s.dipMedian), dipP10Pct: pct(s.dipP10), dipP90Pct: pct(s.dipP90),
    dipWorstPct: pct(s.dipWorst), peakMedianPct: pct(s.peakMedian), endMedianPct: pct(s.endMedian),
    dipped20: countShare(s.dipped20), dipped30: countShare(s.dipped30), dipped50: countShare(s.dipped50),
    wokeDown20: countShare(s.wokeDown20), wokeUp20: countShare(s.wokeUp20),
    recovered: countShare(s.recovered),
    genericAlert: { thresholdPct: -10, wakes: s.genericAlert.wakes, n: s.genericAlert.n, sharePct: pct(s.genericAlert.share, 1) },
    windowsWithDeadHours: s.incompleteWindows,
  };
}
const pathOut = (path) => path.map((p) => ({
  offsetHours: +p.offsetHours.toFixed(2), atUtc: iso(p.ts), changePct: pct(p.change) }));
const crossingOut = (c, thresholdPct) => c == null ? null : {
  thresholdPct, episodes: c.episodes,
  firstOffsetHours: c.firstOffsetHours, firstAtUtc: c.firstTs ? iso(c.firstTs) : null,
  endedBelow: c.endedBelow };
function replayOut(r, suggestedPct) {
  if (!r) return null;
  return {
    rule: r.rule, startUtc: iso(r.startTs), endUtc: iso(r.startTs + 8 * 3600),
    dipPct: pct(r.dip), peakPct: pct(r.peak), endPct: pct(r.end),
    candles: r.candles, expectedCandles: r.expectedCandles,
    deeperThan: r.deeperThan, n: r.n, path: pathOut(r.path),
    genericAlert: crossingOut(r.generic, -10),
    calibratedAlert: crossingOut(r.calibrated, suggestedPct),
  };
}

async function ohlcv(pool, timeframe, aggregate, limit, opts) {
  const j = await cgJson(
    `/onchain/networks/solana/pools/${pool}/ohlcv/${timeframe}?aggregate=${aggregate}&limit=${limit}&currency=usd`, opts);
  return j ? { candles: normaliseCandles(j.data?.attributes?.ohlcv_list), meta: j.meta ?? null } : null;
}

async function solControl() {
  try {
    const { value } = await cached("control:sol", TTL.control, async () => {
      const h = await ohlcv(SOL_CONTROL_POOL, "hour", 1, 336, { allow404: true });
      if (!h?.candles.length) return null;
      const a = analyze(h.candles);
      const s = a.horizons[8].stats;
      return {
        symbol: "SOL", quoteSymbol: h.meta?.quote?.symbol ?? "USDC", pool: SOL_CONTROL_POOL,
        fetchedAtUtc: new Date().toISOString(), dataThroughUtc: iso(a.lastTs + 3600),
        n: s?.n ?? 0, dipMedianPct: pct(s?.dipMedian), dipWorstPct: pct(s?.dipWorst),
        genericAlert: s ? { thresholdPct: -10, wakes: s.genericAlert.wakes, n: s.genericAlert.n, sharePct: pct(s.genericAlert.share, 1) } : null,
        stripDipPct: a.horizons[8].windows.map((w) => pct(w.dip)),
        note: "The same 8-hour arithmetic on SOL/USDC, so the scale on screen means something.",
      };
    });
    return value;
  } catch (e) { if (e.status === 429) throw e; return null; }
}

const METHOD = {
  path: "Hourly closes (15-minute closes for the 1-hour horizon) — the price you would have seen checking every hour. Raw candle lows are never used: thin pools print anomalous wicks, and a low-based product would report sleeps touching -100% that never happened. Anomalous wicks are counted and printed instead.",
  windows: "A sleep is a complete 1/4/8/24-hour window starting at a candle open, every hour, in the last 7 days or the coin's whole life if it is younger. Windows overlap, so n is sleeps that happened, not independent nights. Hours with no candle stay holes.",
  limits: [
    "Descriptive, not a forecast. '23 of 30 sleeps' is history, not a probability for tonight, and there is no score.",
    "Trend is included in the dip, because that is what the person who slept experienced. The 24-hour change is printed beside it.",
    "The close path can miss a deeper move inside the hour. That is the price of not trusting wicks.",
    "One main pool per coin (most unique traders, mint as base). Reserve is CoinGecko's reported figure, not verified against the vault.",
    "The night guard checks periodically (Android WorkManager, at least 15 minutes, subject to Doze). It is not a real-time alarm.",
  ],
  endpoints: [
    "GET /onchain/networks/solana/tokens/{mint}/pools",
    "GET /onchain/networks/solana/pools/{pool}/ohlcv/hour?aggregate=1&limit=336",
    "GET /onchain/networks/solana/pools/{pool}/ohlcv/minute?aggregate=15&limit=672",
    "GET /onchain/pools/megafilter (live examples only)",
    "GET /onchain/networks/solana/pools/{pool} (night guard price)",
  ],
};

export async function checkMint(mint) {
  if (!isSolanaAddress(mint ?? "")) {
    const e = new Error("That is not a Solana mint address (base58, 32 bytes). Overnight takes a mint, never a ticker — a ticker can mean a hundred different tokens.");
    e.code = "INVALID_MINT"; e.status = 400; throw e;
  }
  const { value, ...cacheInfo } = await cached(`check:${mint}`, TTL.check, async () => {
    const m = { calls: 0, endpoints: [] };
    return meter.run(m, async () => {
      const poolsJson = await cgJson(
        `/onchain/networks/solana/tokens/${mint}/pools?include=dex,base_token,quote_token`, { allow404: true });
      const pools = (poolsJson?.data ?? []).map((p) => parsePool(p, poolsJson.included ?? []));
      const sel = selectMainPool(pools, mint);
      if (!sel.main) {
        const e = new Error(pools.length
          ? `This mint only appears as the quote side of other pairs (${sel.poolsWithMintAsQuote} pools). There is no pool where it is the coin being traded, so there is no sleep history to measure.`
          : "No Solana pool found for this mint on CoinGecko. Either it has never traded in a tracked pool, or the mint is wrong.");
        e.code = pools.length ? "QUOTE_ONLY" : "NO_POOL"; e.status = 404;
        e.detail = { mint, poolsSeen: sel.poolsSeen, poolsWithMintAsQuote: sel.poolsWithMintAsQuote };
        throw e;
      }
      const pool = sel.main;
      const [hourly, min15] = await Promise.all([
        ohlcv(pool.address, "hour", 1, 336),
        ohlcv(pool.address, "minute", 15, 672, { allow404: true }),
      ]);
      if (!hourly?.candles.length) {
        const e = new Error("The main pool exists but CoinGecko returned no hourly candles for it yet. Too new to have a sleep history.");
        e.code = "NO_CANDLES"; e.status = 404; e.detail = { mint, pool: pool.address }; throw e;
      }
      const a = analyze(hourly.candles, min15?.candles ?? []);
      const control = pool.address === SOL_CONTROL_POOL || mint === WRAPPED_SOL ? null : await solControl();
      const s8 = a.horizons[8].stats, sleeps = a.horizons[8].windows;
      const fetchedAtUtc = new Date().toISOString();
      const sym = pool.base.symbol ?? "this coin";
      const headline = s8 ? {
        typicalDipPct: pct(s8.dipMedian, 1),
        line: `${sleeps.length} 8-hour sleeps ${a.youngerThan7d ? "have ever happened" : "in the last 7 days"} in ${sym}. The typical dip was ${pct(s8.dipMedian, 1)}%.`,
        genericLine: `A generic -10% alert would have woken you on ${s8.genericAlert.wakes} of ${s8.n} of them` +
          (control?.genericAlert ? ` — and on ${control.genericAlert.wakes} of ${control.genericAlert.n} sleeps in SOL.` : "."),
        recoveryLine: s8.recovered
          ? `Of the ${s8.recovered.of} sleeps that dipped at least 20%, ${s8.recovered.count} had recovered above -5% by morning.`
          : `No sleep in the period dipped as far as 20%.`,
      } : { typicalDipPct: null, line: `No complete 8-hour sleep has happened in ${sym} yet.`, genericLine: null, recoveryLine: null };

      return {
        service: "overnight", mint,
        token: { name: pool.base.name, symbol: pool.base.symbol, imageUrl: pool.base.imageUrl },
        pool: {
          address: pool.address, name: pool.name, dex: pool.dex, dexName: pool.dexName,
          quote: { mint: pool.quote.mint, symbol: pool.quote.symbol, name: pool.quote.name },
          createdAtUtc: pool.createdAtUtc,
          ageHours: pool.createdAtUtc ? +((Date.now() - Date.parse(pool.createdAtUtc)) / 3600_000).toFixed(1) : null,
          reserveUsdReported: pool.reserveUsdReported, volume24hUsd: pool.volume24hUsd,
          uniqueTraders24h: pool.uniqueTraders24h, priceUsd: pool.priceUsd,
          change1hPct: pool.change1hPct, change24hPct: pool.change24hPct,
          selection: {
            rule: "Mint as base token, most unique traders in 24 h, 24 h volume as tiebreak. Reserve never decides.",
            poolsSeen: sel.poolsSeen, poolsWithMintAsBase: sel.poolsWithMintAsBase,
            poolsWithMintAsQuote: sel.poolsWithMintAsQuote,
            coverage: "First page of CoinGecko tokens/{mint}/pools (up to 20 pools).",
          },
        },
        fetchedAtUtc, dataThroughUtc: iso(a.lastTs + 3600),
        period: {
          label: a.youngerThan7d ? "the coin's whole life (younger than 7 days)" : "last 7 days",
          youngerThan7d: a.youngerThan7d, primaryHorizonHours: 8, overlappingWindows: true,
        },
        candles: {
          hourly: a.candles, spanHours: a.spanHours, firstUtc: iso(a.firstTs), lastUtc: iso(a.lastTs),
          missingHours: a.missingHours, deadHours7d: a.deadHours7d,
          anomalousWicks: {
            count: a.anomalous.count, of: a.anomalous.of,
            definition: "low below half of min(open, close), or high above twice max(open, close). Counted and printed, never used.",
            worst: a.anomalous.worst ? {
              atUtc: iso(a.anomalous.worst.ts), open: a.anomalous.worst.open,
              high: a.anomalous.worst.high, low: a.anomalous.worst.low, close: a.anomalous.worst.close,
            } : null,
          },
        },
        confidence: a.confidence,
        normalHour: { p50Pct: pct(a.normalHour.p50), p90Pct: pct(a.normalHour.p90), n: a.normalHour.n,
          note: "Absolute hourly close-to-close move, last 7 days, consecutive hours only." },
        headline,
        horizons: Object.fromEntries(Object.entries(a.horizons).map(([h, x]) => [h, {
          hours: +h, candleMinutes: x.candleMinutes, note: x.note, stats: statsOut(x.stats),
          strip: x.windows.map((w) => ({ startUtc: iso(w.startTs), dipPct: pct(w.dip), endPct: pct(w.end) })),
        }])),
        // Every 8-hour sleep with its real staircase, so tapping any mark in
        // the strip replays that exact night with no second call.
        sleeps8: sleeps.map((w) => ({
          startUtc: iso(w.startTs), dipPct: pct(w.dip), peakPct: pct(w.peak), endPct: pct(w.end),
          candles: w.candles, expectedCandles: w.expectedCandles, path: pathOut(w.path),
        })),
        history8: a.history8 ? {
          note: "All fetched hourly history (up to 336 candles), beside the last 7 days — a calm week can have a cliff just behind it.",
          stats: statsOut(a.history8.stats),
        } : null,
        wakeCurve8: wakeCurve(sleeps),
        suggestedThreshold: a.suggested,
        genericAlert: s8 ? { thresholdPct: -10, wakes: s8.genericAlert.wakes, n: s8.n, sharePct: pct(s8.genericAlert.share, 1) } : null,
        replays: a.replays ? {
          typical: replayOut(a.replays.typical, a.suggested.thresholdPct),
          worst: replayOut(a.replays.worst, a.suggested.thresholdPct),
          latest: replayOut(a.replays.latest, a.suggested.thresholdPct),
          note: "Real hourly closes from the candles already fetched. The staircase is the data; nothing is smoothed or interpolated.",
        } : null,
        control,
        verdictHash: verdictHash({ mint, pool: pool.address, lastCandleTs: a.lastTs, sleeps8: sleeps }),
        method: METHOD,
        cost: { upstreamCalls: m.calls, endpoints: m.endpoints,
          note: "3 calls for a cold mint (pools + hourly + 15-minute), plus 1 when the cached SOL control is also cold. A cache hit costs 0." },
        attribution: ATTRIBUTION,
      };
    });
  });
  return { ...value, cache: cacheInfo, cost: cacheInfo.hit
    ? { ...value.cost, upstreamCalls: 0, endpoints: [], note: `Served from the ${TTL.check / 60000}-minute cache. The verdict below was fetched at ${value.fetchedAtUtc}.` }
    : value.cost };
}

export async function liveExamples() {
  const { value, ...cacheInfo } = await cached("examples", TTL.examples, async () => {
    const m = { calls: 0, endpoints: [] };
    return meter.run(m, async () => {
      const INC = "include=dex,base_token,quote_token";
      const pages = await Promise.all([1, 2].map((p) => cgJson(
        `/onchain/pools/megafilter?page=${p}&networks=solana&sort=h24_volume_usd_desc&pool_created_hour_min=24&pool_created_hour_max=168&h24_volume_usd_min=100000&reserve_in_usd_min=20000&${INC}`)));
      const pools = pages.flatMap((j) => (j.data ?? []).map((p) => parsePool(p, j.included ?? [])));
      const candidates = credibleFresh(pools);
      const examples = [], shownSymbols = new Set();
      for (const pool of candidates) {
        if (examples.length >= 3 || m.calls >= 8) break;
        // Two different mints can share a ticker (live on 2026-12-11: two
        // credible TWO pools). The home screen shows one of each symbol; the
        // mint is still printed, because the symbol never was the identity.
        if (shownSymbols.has(pool.base.symbol?.toUpperCase())) continue;
        const h = await ohlcv(pool.address, "hour", 1, 336, { allow404: true });
        if (!h?.candles.length) continue;
        const a = analyze(h.candles);
        const s = a.horizons[8].stats;
        if (!s || s.n < RULES.minSleepsToCalibrate) continue;
        shownSymbols.add(pool.base.symbol?.toUpperCase());
        examples.push({
          mint: pool.base.mint, symbol: pool.base.symbol, name: pool.base.name,
          quoteSymbol: pool.quote.symbol, dexName: pool.dexName ?? pool.dex, pool: pool.address,
          uniqueTraders24h: pool.uniqueTraders24h, volume24hUsd: pool.volume24hUsd,
          change24hPct: pool.change24hPct, createdAtUtc: pool.createdAtUtc,
          n: s.n, dipMedianPct: pct(s.dipMedian), dipWorstPct: pct(s.dipWorst),
          genericAlert: { thresholdPct: -10, wakes: s.genericAlert.wakes, n: s.n, sharePct: pct(s.genericAlert.share, 1) },
          stripDipPct: a.horizons[8].windows.map((w) => pct(w.dip)),
          confidence: a.confidence, dataThroughUtc: iso(a.lastTs + 3600),
        });
      }
      return {
        service: "overnight", fetchedAtUtc: new Date().toISOString(),
        rule: "Found live, never pinned: Solana pools 24-168 hours old, at least $100k 24 h volume and $20k reported reserve (CoinGecko megafilter, 2 pages), then at least 400 unique traders, trader repetition under 15 so machine pools do not contaminate the volatility, a showable name, and at least 10 complete 8-hour sleeps. Most unique traders first.",
        poolsSeen: pools.length, credibleCandidates: candidates.length,
        examples, control: await solControl(),
        cost: { upstreamCalls: m.calls, endpoints: m.endpoints },
        attribution: ATTRIBUTION,
      };
    });
  });
  return { ...value, cache: cacheInfo };
}

// The night guard's one cheap question. Pool, not mint, on purpose: the guard
// watches the exact pool the verdict measured, and the base mint comes back
// so the phone can prove it is still looking at the same coin.
export async function poolPrice(pool) {
  if (!isSolanaAddress(pool ?? "")) {
    const e = new Error("pool must be a Solana pool address (base58, 32 bytes).");
    e.code = "INVALID_POOL"; e.status = 400; throw e;
  }
  const { value, ...cacheInfo } = await cached(`price:${pool}`, TTL.price, async () => {
    const m = { calls: 0, endpoints: [] };
    return meter.run(m, async () => {
      const j = await cgJson(`/onchain/networks/solana/pools/${pool}?include=base_token,quote_token,dex`, { allow404: true });
      if (!j?.data) {
        const e = new Error("CoinGecko does not know this pool.");
        e.code = "NO_POOL"; e.status = 404; throw e;
      }
      const p = parsePool(j.data, j.included ?? []);
      return {
        service: "overnight", pool: p.address, name: p.name, dexName: p.dexName ?? p.dex,
        baseMint: p.base.mint, symbol: p.base.symbol, quoteSymbol: p.quote.symbol,
        priceUsd: p.priceUsd, change1hPct: p.change1hPct, change24hPct: p.change24hPct,
        reserveUsdReported: p.reserveUsdReported, volume24hUsd: p.volume24hUsd,
        uniqueTraders24h: p.uniqueTraders24h,
        fetchedAtUtc: new Date().toISOString(),
        cost: { upstreamCalls: m.calls, endpoints: m.endpoints },
        attribution: ATTRIBUTION,
      };
    });
  });
  return { ...value, cache: cacheInfo };
}

// ---------- wallet identity: Digital Asset Links ----------
// The wallet shows our name and icon from this domain; verification needs the
// SHA-256 of the certificate that signed the installed APK. CI debug signing
// is born per runner, so no fingerprint is baked in here and none is faked:
// set OVERNIGHT_ANDROID_CERT_SHA256 (comma-separated, colons optional) to the
// final APK's certificate and this becomes a real, verifiable statement.
// Until then it is an empty list — honest, and the wallet still lets the user
// decide, exactly as the official Fake Wallet did in our CI gate.
export function assetLinks() {
  const prints = (process.env.OVERNIGHT_ANDROID_CERT_SHA256 ?? "")
    .split(",").map((s) => s.trim().replace(/:/g, "").toUpperCase())
    .filter((s) => /^[0-9A-F]{64}$/.test(s))
    .map((s) => s.match(/../g).join(":"));
  if (!prints.length) return [];
  return [{
    relation: ["delegate_permission/common.handle_all_urls"],
    target: { namespace: "android_app", package_name: PACKAGE, sha256_cert_fingerprints: prints },
  }];
}

// ---------- HTTP ----------
export function sendJson(res, status, obj) {
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8", "cache-control": "no-store",
    "access-control-allow-origin": "*", "access-control-allow-methods": "GET",
  });
  res.end(JSON.stringify(obj));
}

const buckets = new Map();
function rateLimited(ip, cost = 1) {
  const now = Date.now();
  const b = buckets.get(ip) ?? { tokens: 60, at: now };
  b.tokens = Math.min(60, b.tokens + ((now - b.at) / 60_000) * 60);
  b.at = now;
  if (buckets.size > 2000) buckets.clear();
  if (b.tokens < cost) { buckets.set(ip, b); return true; }
  b.tokens -= cost; buckets.set(ip, b); return false;
}

export async function handleApi(req, res, url) {
  const path = url.pathname;
  if (path === "/.well-known/assetlinks.json" || path === "/api/assetlinks") {
    if (req.method !== "GET") { sendJson(res, 405, { error: "GET only" }); return true; }
    sendJson(res, 200, assetLinks()); return true;
  }
  if (!path.startsWith("/api/")) return false;
  if (req.method === "OPTIONS") { sendJson(res, 204, {}); return true; }
  if (req.method !== "GET") { sendJson(res, 405, { error: "GET only", code: "METHOD" }); return true; }
  if (path === "/api/health") {
    sendJson(res, 200, {
      ok: true, service: "overnight", hasApiKey: hasApiKey(),
      mode: hasApiKey() ? "live" : "no-key", package: PACKAGE,
      assetlinksConfigured: assetLinks().length > 0,
      routes: ["/api/check?mint=", "/api/examples", "/api/price?pool=", "/api/health", "/.well-known/assetlinks.json"],
      rules: RULES, cacheTtlSeconds: Object.fromEntries(Object.entries(TTL).map(([k, v]) => [k, v / 1000])),
      note: "A narrow backend, not a CoinGecko proxy. The key lives only in server environment variables.",
      attribution: ATTRIBUTION,
    });
    return true;
  }
  if (!["/api/check", "/api/examples", "/api/price"].includes(path)) {
    sendJson(res, 404, { error: "Unknown API route. Overnight answers /api/check, /api/examples, /api/price and /api/health — it is not a proxy.", code: "UNKNOWN_ROUTE" });
    return true;
  }
  const ip = req.headers["x-forwarded-for"]?.split(",")[0]?.trim() || req.socket?.remoteAddress || "?";
  if (rateLimited(ip, path === "/api/price" ? 1 : 2)) {
    sendJson(res, 429, { error: "Too many requests from this client — wait a minute and try again.", code: "CLIENT_RATE_LIMITED" });
    return true;
  }
  if (!hasApiKey()) {
    sendJson(res, 503, { error: "Server has no COINGECKO_API_KEY configured. See server/.env.example. Overnight shows live verdicts only, so there is no fake demo to fall back to.", code: "NO_API_KEY" });
    return true;
  }
  if (path === "/api/check") { sendJson(res, 200, await checkMint(url.searchParams.get("mint")?.trim())); return true; }
  if (path === "/api/examples") { sendJson(res, 200, await liveExamples()); return true; }
  const pools = (url.searchParams.get("pools") ?? url.searchParams.get("pool") ?? "")
    .split(",").map((s) => s.trim()).filter(Boolean);
  if (!pools.length || pools.length > 5) {
    sendJson(res, 400, { error: "Give pool= (one pool) or pools= (up to 5, comma-separated). The guard watches pools, not the market.", code: "INVALID_POOL" });
    return true;
  }
  const prices = await Promise.all(pools.map(poolPrice));
  sendJson(res, 200, pools.length === 1 && !url.searchParams.get("pools") ? prices[0]
    : { service: "overnight", prices, attribution: ATTRIBUTION });
  return true;
}

export async function handleApiSafely(req, res, url) {
  try { return await handleApi(req, res, url); }
  catch (e) {
    if (!url.pathname.startsWith("/api/") && url.pathname !== "/.well-known/assetlinks.json") return false;
    sendJson(res, e.status ?? 502, { error: e.message ?? "Upstream error", code: e.code ?? null, ...(e.detail ?? {}) });
    return true;
  }
}
