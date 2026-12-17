import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function DistributedSystemsTab({ onNotify }) {
  const [telemetry, setTelemetry] = useState(null);
  const [stampedeRes, setStampedeRes] = useState(null);
  const [loadRes, setLoadRes] = useState(null);
  const [raceRes, setRaceRes] = useState(null);
  const [bpLimit, setBpLimit] = useState(60);
  const [busy, setBusy] = useState(false);

  const loadTelemetry = async () => {
    const res = await fetch(`${API_BASE}/api/v1/distributed/telemetry`);
    if (res.ok) {
      const data = await res.json();
      setTelemetry(data);
      setBpLimit(data.clusterAndBackpressure?.maxInFlightLimit ?? 60);
    }
  };

  useEffect(() => {
    loadTelemetry();
  }, []);

  const handleStampedeTest = async () => {
    setBusy(true);
    const res = await fetch(`${API_BASE}/api/v1/distributed/cache/stampede`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode: 'AIRPORT_ZONE', threads: 200 }),
    });
    if (res.ok) {
      const d = await res.json();
      setStampedeRes(d);
      onNotify(`Stampede 200 threads coalesced into ${d.actualDbQueriesExecuted} DB query!`);
      loadTelemetry();
    }
    setBusy(false);
  };

  const handleInvalidateCache = async () => {
    await fetch(`${API_BASE}/api/v1/distributed/cache/invalidate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode: 'AIRPORT_ZONE' }),
    });
    onNotify('L1 Caffeine + L2 Redis cache invalidated (F63)!');
    loadTelemetry();
  };

  const handleToggleChaos = async () => {
    const nextOutage = !telemetry?.circuitBreaker?.simulateOutageActive;
    await fetch(`${API_BASE}/api/v1/distributed/chaos/redis`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ simulateOutage: nextOutage }),
    });
    if (nextOutage) {
      await fetch(`${API_BASE}/api/v1/surge/quote`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ zoneCode: 'AIRPORT_ZONE', activeDemand: 120, availableSupply: 30 }),
      });
    }
    onNotify(nextOutage ? 'Chaos Redis Outage ON — Circuit Breaker & Graceful Degradation active!' : 'Redis restored — Circuit CLOSED');
    loadTelemetry();
  };

  const handleSaveBackpressure = async (e) => {
    e.preventDefault();
    await fetch(`${API_BASE}/api/v1/distributed/backpressure/limit`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ maxInFlightLimit: Number(bpLimit) }),
    });
    onNotify(`Backpressure concurrency gate set to ${bpLimit} in-flight requests (F74)`);
    loadTelemetry();
  };

  const handleRunLoad = async () => {
    setBusy(true);
    const res = await fetch(`${API_BASE}/api/v1/distributed/benchmark/load`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ totalRequests: 500, concurrency: 50, zoneCode: 'AIRPORT_ZONE' }),
    });
    if (res.ok) {
      setLoadRes(await res.json());
      loadTelemetry();
    }
    setBusy(false);
  };

  const handleRunRace = async () => {
    setBusy(true);
    const res = await fetch(`${API_BASE}/api/v1/distributed/benchmark/race`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ threads: 50 }),
    });
    if (res.ok) {
      const r = await res.json();
      setRaceRes(r);
      onNotify(`50-Thread Race Complete: Duplicate Redemptions = ${r.duplicateQuoteRedemptions}`);
    }
    setBusy(false);
  };

  const cache = telemetry?.multiLevelCache || {};
  const cb = telemetry?.circuitBreaker || {};
  const outbox = telemetry?.transactionalOutbox || {};
  const cluster = telemetry?.clusterAndBackpressure || {};
  const pool = cluster.hikariConnectionPool || {};

  return (
    <div className="space-y-6 text-xs">
      {/* Top Architecture KPIs (F61-F64, F68, F71, F74) */}
      <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">L1 + L2 Hit Ratio (F62)</div>
          <div className="text-xl font-black text-sky-400 mt-1">{cache.effectiveCacheHitRatioPercent ?? 100}%</div>
          <div className="text-slate-500 mt-0.5">L1: {cache.l1CaffeineHits ?? 0} • L2: {cache.l2RedisHits ?? 0}</div>
        </div>
        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">Redis Circuit Breaker (F71)</div>
          <div className={`text-xl font-black mt-1 ${cb.circuitState === 'OPEN' ? 'text-rose-400' : 'text-emerald-400'}`}>
            {cb.circuitState || 'CLOSED'}
          </div>
          <div className="text-slate-500 mt-0.5">Degraded Fallbacks: {cb.gracefulDegradedFallbacks ?? 0}</div>
        </div>
        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">HikariCP Pool (F68)</div>
          <div className="text-xl font-black text-indigo-400 mt-1">{pool.activeConnections ?? 0} / {pool.maximumPoolSize ?? 10}</div>
          <div className="text-slate-500 mt-0.5">Idle: {pool.idleConnections ?? 0} • Awaiting: {pool.threadsAwaitingConnection ?? 0}</div>
        </div>
        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">Backpressure Shed 503 (F74)</div>
          <div className="text-xl font-black text-violet-400 mt-1">{cluster.totalSheddedRequests503 ?? 0}</div>
          <div className="text-slate-500 mt-0.5">Gate Limit: {cluster.maxInFlightLimit ?? 60} reqs</div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Multi-Level Cache + Stampede Guard + Chaos Circuit Breaker (F61-F64, F71-F73) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <h2 className="text-base font-bold text-white">L1 Caffeine + L2 Redis &amp; Circuit Breaker (F61–F64, F71–F73)</h2>
          <div className="flex flex-wrap gap-2">
            <button type="button" disabled={busy} onClick={handleStampedeTest} className="bg-indigo-500 text-white font-bold px-3.5 py-2 rounded-xl cursor-pointer">
              Test 200-Thread Stampede (F64)
            </button>
            <button type="button" onClick={handleInvalidateCache} className="bg-slate-800 text-sky-300 font-bold px-3.5 py-2 rounded-xl cursor-pointer">
              Invalidate L1+L2 (F63)
            </button>
            <button type="button" onClick={handleToggleChaos} className={`font-bold px-3.5 py-2 rounded-xl cursor-pointer ${cb.simulateOutageActive ? 'bg-emerald-600 text-white' : 'bg-rose-600 text-white'}`}>
              {cb.simulateOutageActive ? 'Restore Redis (Close Circuit)' : 'Chaos: Break Redis (F71–F73)'}
            </button>
          </div>

          {stampedeRes && (
            <div className="bg-indigo-950/50 border border-indigo-500/30 p-3.5 rounded-2xl font-mono space-y-1">
              <div className="text-sky-300 font-bold">Singleflight Stampede Proof ({stampedeRes.zoneCode})</div>
              <div>Concurrent Misses: {stampedeRes.concurrentCacheMissRequests} → Actual DB Queries: <b className="text-emerald-400">{stampedeRes.actualDbQueriesExecuted}</b> (Coalesced: {stampedeRes.stampedeRequestsCoalesced})</div>
            </div>
          )}

          {/* Backpressure & Horizontal Cluster (F69, F70, F74) */}
          <div className="pt-3 border-t border-slate-800 space-y-2.5">
            <div className="font-bold text-slate-300">Horizontal Scaling Nodes &amp; Backpressure Gate (F69, F70, F74)</div>
            <div className="flex flex-wrap gap-1.5">
              {(cluster.activeClusterNodes || []).map((n) => (
                <span key={n} className="bg-[#080912] border border-slate-700 px-2.5 py-1 rounded-lg font-mono text-sky-300">{n}</span>
              ))}
            </div>
            <form onSubmit={handleSaveBackpressure} className="flex gap-2 items-center">
              <input type="number" value={bpLimit} onChange={(e) => setBpLimit(e.target.value)} className="w-28 bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 text-white" />
              <button type="submit" className="bg-violet-600 text-white font-bold px-3.5 py-1.5 rounded-xl cursor-pointer">Set Max In-Flight (F74)</button>
            </form>
          </div>
        </div>

        {/* Transactional Outbox + Async Fan-Out Consumers (F65 & F66) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Transactional Outbox &amp; Async Fan-Out (F65–F66)</h2>
            <button type="button" onClick={loadTelemetry} className="text-sky-400 font-bold hover:underline cursor-pointer">Refresh</button>
          </div>
          <div className="grid grid-cols-3 gap-2 text-center">
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Audit Consumer</div><div className="text-lg font-black text-sky-400">{outbox.auditConsumerProcessed ?? 0}</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Analytics Worker</div><div className="text-lg font-black text-indigo-400">{outbox.analyticsConsumerProcessed ?? 0}</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Notifications</div><div className="text-lg font-black text-violet-400">{outbox.notificationConsumerSent ?? 0}</div></div>
          </div>
          <div className="space-y-1.5 max-h-40 overflow-y-auto">
            {(Array.isArray(outbox.recentEvents) ? outbox.recentEvents : []).slice(0, 5).map((ev) => (
              <div key={ev.eventId} className="bg-[#080912] border border-slate-800 px-3 py-2 rounded-xl flex justify-between items-center">
                <span className="font-mono text-slate-300">{ev.eventId} • {ev.payloadSummary}</span>
                <span className="text-emerald-400 font-bold">{ev.status}</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Multi-Threaded Performance & Race Benchmark Engine (F67 & F75) */}
      <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-bold text-white">Concurrent Load &amp; Zero-Duplicate Race Benchmark Engine (F67 &amp; F75)</h2>
            <p className="text-slate-400">Measures Pure Pricing Latency, End-to-End P50/P95/P99, Throughput, and Atomic Redemption Race Safety</p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button type="button" disabled={busy} onClick={handleRunLoad} className="bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black px-4 py-2 rounded-xl cursor-pointer">
              {busy ? 'Running...' : 'Run 500-Req Concurrent Load'}
            </button>
            <button type="button" disabled={busy} onClick={handleRunRace} className="bg-violet-600 text-white font-black px-4 py-2 rounded-xl cursor-pointer">
              Test 50-Thread Redemption Race
            </button>
          </div>
        </div>

        {loadRes && (
          <div className="grid grid-cols-2 md:grid-cols-6 gap-3 text-center">
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Pure Engine P50</div><div className="text-base font-black text-emerald-400">{loadRes.purePricingP50Ms} ms</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">API P50</div><div className="text-base font-black text-sky-400">{loadRes.apiP50LatencyMs} ms</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">API P95</div><div className="text-base font-black text-indigo-400">{loadRes.apiP95LatencyMs} ms</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">API P99</div><div className="text-base font-black text-violet-400">{loadRes.apiP99LatencyMs} ms</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Throughput</div><div className="text-base font-black text-white">{loadRes.throughputRequestsPerSec} req/s</div></div>
            <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Error Rate</div><div className="text-base font-black text-emerald-400">{loadRes.errorRatePercent}%</div></div>
          </div>
        )}

        {raceRes && (
          <div className="bg-emerald-950/40 border border-emerald-500/30 p-4 rounded-2xl flex flex-wrap items-center justify-between gap-2 font-mono">
            <span className="text-emerald-300 font-bold">Quote {raceRes.quoteId} • {raceRes.competingConcurrentThreads} Simultaneous Threads</span>
            <span className="text-white">Redeemed: <b>{raceRes.successfulRedemptions}</b> • Blocked: <b>{raceRes.blockedDuplicateAttempts}</b> • Duplicate Redemptions: <b className="text-emerald-400">{raceRes.duplicateQuoteRedemptions}</b></span>
          </div>
        )}
      </div>
    </div>
  );
}

