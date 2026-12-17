import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function ObservabilityDashboardTab({ onNotify }) {
  const [obs, setObs] = useState(null);
  const [selectedTrace, setSelectedTrace] = useState(null);
  const [zoneFilter, setZoneFilter] = useState('ALL');
  const [logSearch, setLogSearch] = useState('');

  const loadObservability = async () => {
    const res = await fetch(`${API_BASE}/api/v1/observability/overview`);
    if (res.ok) {
      const data = await res.json();
      setObs(data);
      if (!selectedTrace && data.auditLedgerTraces?.length > 0) {
        setSelectedTrace(data.auditLedgerTraces[0]);
      }
    }
  };

  useEffect(() => {
    loadObservability();
  }, []);

  const handleSimulateQuote = async () => {
    const zones = ['INDORE_CENTRAL', 'INDORE_AIRPORT', 'MUMBAI_BKC', 'BLR_KORAMANGALA'];
    const z = zones[Math.floor(Math.random() * zones.length)];
    const d = 95 + Math.floor(Math.random() * 110);
    await fetch(`${API_BASE}/api/v1/surge/quote`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode: z, activeDemand: d, availableSupply: 32, distanceKm: 7.5, durationMin: 18 }),
    });
    onNotify(`New pricing quote traced for ${z} (Demand=${d})!`);
    loadObservability();
  };

  if (!obs) return <div className="text-slate-400 text-xs p-6">Loading Observability Telemetry...</div>;

  const lat = obs.latencyPercentiles || {};
  const tp = obs.throughputAndErrors || {};
  const sla = obs.sliSloSla || {};
  const cache = obs.cachePerformance || {};
  const trend = Array.isArray(obs.surgeTrendSeries) ? obs.surgeTrendSeries : [];
  const traces = Array.isArray(obs.auditLedgerTraces) ? obs.auditLedgerTraces : [];
  const logs = Array.isArray(obs.structuredJsonLogs) ? obs.structuredJsonLogs : [];
  const alerts = Array.isArray(obs.activeAlerts) ? obs.activeAlerts : [];
  const zoneAvgs = Object.entries(obs.zoneAvgSurgeAnalytics || {});
  const tenantUsage = Object.entries(obs.tenantUsageBreakdown || {});

  const filteredTraces = zoneFilter === 'ALL' ? traces : traces.filter((t) => t.zoneCode === zoneFilter);
  const filteredLogs = logs.filter((l) => JSON.stringify(l).toLowerCase().includes(logSearch.toLowerCase()));

  // SVG Surge Trend Chart Coordinates (F90)
  const maxSurge = Math.max(2.6, ...trend.map((p) => p.surgeMultiplier || 1.0));
  const minSurge = 1.0;
  const chartPts = trend.map((p, idx) => {
    const x = trend.length <= 1 ? 260 : 30 + (idx / (trend.length - 1)) * 460;
    const y = 135 - (((p.surgeMultiplier - minSurge) / ((maxSurge - minSurge) || 1)) * 105);
    return { ...p, x, y };
  });
  const linePath = chartPts.map((p, i) => `${i === 0 ? 'M' : 'L'} ${p.x} ${p.y}`).join(' ');
  const areaPath = chartPts.length > 0 ? `${linePath} L ${chartPts[chartPts.length - 1].x} 145 L ${chartPts[0].x} 145 Z` : '';

  const activeTrace = selectedTrace || traces[0];
  const traceTotal = Math.max(0.1, activeTrace?.totalServerMs || 1);

  return (
    <div className="space-y-6 text-xs">
      {/* Top SLI / SLO / SLA + P50/P95/P99 + Throughput + Cache Row (F91-F94, F99) */}
      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        <div className="bg-gradient-to-br from-indigo-950/80 to-[#101324] border border-indigo-500/40 p-4 rounded-2xl">
          <div className="flex justify-between items-center">
            <span className="text-indigo-300 font-bold">SLI / SLO / SLA (F99)</span>
            <span className="bg-emerald-500/20 text-emerald-300 px-2 py-0.5 rounded font-mono font-bold">{sla.slaStatus}</span>
          </div>
          <div className="text-xl font-black text-white mt-1">SLI {sla.sliAvailabilityPercent}% <span className="text-slate-400 text-xs font-normal">/ SLO {sla.sloInternalTargetPercent}%</span></div>
          <div className="text-sky-300 mt-1 font-mono">SLA {sla.slaCustomerCommitmentPercent}% • Budget Left: {sla.errorBudgetRemainingPercent}%</div>
        </div>

        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">Latency Percentiles (F91)</div>
          <div className="text-lg font-black text-sky-400 mt-1">P50: {lat.p50Ms}ms • P95: {lat.p95Ms}ms</div>
          <div className="text-slate-400 mt-1 font-mono">P99: {lat.p99Ms}ms ({lat.sampleSize} traces)</div>
        </div>

        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">Throughput &amp; Error Rate (F92/F93)</div>
          <div className="text-lg font-black text-indigo-400 mt-1">{tp.requestsPerSecond} req/s</div>
          <div className="text-emerald-400 mt-1 font-mono">Error Rate: {tp.errorRatePercent}% • 503 Shed: {tp.shedded503Count ?? 0}</div>
        </div>

        <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
          <div className="text-slate-400">Cache Hits &amp; Evictions (F94)</div>
          <div className="text-lg font-black text-violet-400 mt-1">{cache.effectiveCacheHitRatioPercent ?? 100}% Hit</div>
          <div className="text-slate-400 mt-1 font-mono">L1: {cache.l1CaffeineHits ?? 0} • Evictions: {cache.manualAndPolicyEvictions ?? 0}</div>
        </div>
      </div>

      {/* Historical Pricing Analytics + Surge Trend Chart & Distributed Trace Waterfall (F89, F90, F95) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        <div className="lg:col-span-7 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex flex-wrap justify-between items-center gap-2">
            <div>
              <h2 className="text-base font-bold text-white">Historical Pricing Analytics &amp; Surge Trend (F89 &amp; F90)</h2>
              <p className="text-slate-400">Real-time multiplier trajectory &amp; zone-wise historical surge averages</p>
            </div>
            <button type="button" onClick={handleSimulateQuote} className="bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black px-3.5 py-2 rounded-xl cursor-pointer">
              + Sample Live Quote
            </button>
          </div>

          <svg viewBox="0 0 520 165" className="w-full h-44 bg-[#080912] border border-slate-800 rounded-2xl">
            <defs>
              <linearGradient id="surgeGrad" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor="#38bdf8" stopOpacity="0.45" />
                <stop offset="100%" stopColor="#6366f1" stopOpacity="0.02" />
              </linearGradient>
            </defs>
            <line x1="30" y1="30" x2="490" y2="30" stroke="#1e293b" strokeDasharray="4,4" />
            <line x1="30" y1="88" x2="490" y2="88" stroke="#1e293b" strokeDasharray="4,4" />
            <line x1="30" y1="145" x2="490" y2="145" stroke="#1e293b" />
            {areaPath && <path d={areaPath} fill="url(#surgeGrad)" />}
            {linePath && <path d={linePath} fill="none" stroke="#38bdf8" strokeWidth="2.5" />}
            {chartPts.map((pt) => (
              <g key={pt.traceId}>
                <circle cx={pt.x} cy={pt.y} r="4.5" fill="#818cf8" stroke="#ffffff" strokeWidth="1.5" />
                <text x={pt.x} y={pt.y - 8} fill="#cbd5e1" fontSize="8" textAnchor="middle" fontFamily="monospace">{pt.surgeMultiplier}x</text>
              </g>
            ))}
          </svg>

          {/* Zone-Wise Historical Average Surge Bars (F89) */}
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2.5">
            {zoneAvgs.map(([z, avg]) => (
              <div key={z} className="bg-[#080912] border border-slate-800 p-3 rounded-xl">
                <div className="flex justify-between font-mono text-[11px]">
                  <span className="text-slate-300 font-bold truncate">{z}</span>
                  <span className="text-sky-400 font-black">{Number(avg).toFixed(2)}x</span>
                </div>
                <div className="w-full bg-slate-800 h-1.5 rounded-full mt-1.5 overflow-hidden">
                  <div className="bg-gradient-to-r from-indigo-500 to-sky-400 h-full" style={{ width: `${Math.min(100, (Number(avg) / 3.0) * 100)}%` }} />
                </div>
              </div>
            ))}
          </div>
        </div>

        {/* Distributed Request Tracing Waterfall (F95) */}
        <div className="lg:col-span-5 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Distributed Trace Waterfall (F95)</h2>
            {activeTrace && <span className="font-mono font-bold text-sky-400">{activeTrace.traceId} • {activeTrace.totalServerMs}ms</span>}
          </div>

          {activeTrace && (
            <div className="space-y-2.5 bg-[#080912] border border-slate-800 p-4 rounded-2xl">
              {[
                { label: 'Authentication', ms: activeTrace.authMs, color: 'bg-sky-500' },
                { label: 'Rate Limiting', ms: activeTrace.rateLimitMs, color: 'bg-indigo-500' },
                { label: 'Rule Retrieval (' + activeTrace.cacheLayer + ')', ms: activeTrace.ruleFetchMs, color: 'bg-violet-500' },
                { label: 'Pricing Algorithm', ms: activeTrace.pricingCalcMs, color: 'bg-emerald-500' },
                { label: 'Quote Storage', ms: activeTrace.quoteStorageMs, color: 'bg-amber-500' },
                { label: 'Outbox & Audit', ms: activeTrace.otherMs, color: 'bg-slate-500' },
              ].map((span) => (
                <div key={span.label} className="space-y-1">
                  <div className="flex justify-between font-mono text-[11px]">
                    <span className="text-slate-300">{span.label}</span>
                    <span className="text-white font-bold">{span.ms} ms</span>
                  </div>
                  <div className="w-full bg-slate-900 h-2 rounded-full overflow-hidden">
                    <div className={`${span.color} h-full rounded-full`} style={{ width: `${Math.max(6, Math.min(100, (span.ms / traceTotal) * 100))}%` }} />
                  </div>
                </div>
              ))}
            </div>
          )}

          <div className="pt-2 border-t border-slate-800 space-y-2">
            <div className="font-bold text-slate-300">Active Alerts &amp; Tenant Usage (F97 &amp; F98)</div>
            {alerts.map((a, i) => (
              <div key={i} className={`px-3 py-2 rounded-xl border font-mono text-[11px] ${a.severity === 'HEALTHY' ? 'bg-emerald-950/40 border-emerald-500/30 text-emerald-300' : 'bg-rose-950/40 border-rose-500/30 text-rose-300'}`}>
                [{a.severity}] {a.rule}: {a.message}
              </div>
            ))}
            <div className="flex flex-wrap gap-2 pt-1">
              {tenantUsage.map(([t, cnt]) => (
                <span key={t} className="bg-[#080912] border border-slate-700 px-2.5 py-1 rounded-lg font-mono text-sky-300">
                  {t}: <b>{cnt}</b> reqs
                </span>
              ))}
            </div>
          </div>
        </div>
      </div>

      {/* Live Pricing Audit Ledger (F88) + Searchable Structured JSON Logs (F96) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        <div className="lg:col-span-7 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
          <div className="flex flex-wrap justify-between items-center gap-2">
            <h2 className="text-base font-bold text-white">Live Pricing Audit Ledger (F88 — Click Row to Trace)</h2>
            <select value={zoneFilter} onChange={(e) => setZoneFilter(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 text-white">
              <option value="ALL">All Zones ({traces.length})</option>
              {zoneAvgs.map(([z]) => <option key={z} value={z}>{z}</option>)}
            </select>
          </div>
          <div className="overflow-x-auto max-h-60">
            <table className="w-full text-left font-mono text-[11px]">
              <thead className="text-slate-400 border-b border-slate-800">
                <tr>
                  <th className="py-2">Trace ID</th>
                  <th>Zone</th>
                  <th>D/S</th>
                  <th>Surge</th>
                  <th>Final Fare</th>
                  <th>Cache</th>
                  <th>Latency</th>
                </tr>
              </thead>
              <tbody>
                {filteredTraces.map((t) => (
                  <tr key={t.traceId} onClick={() => setSelectedTrace(t)} className={`border-b border-slate-800/60 cursor-pointer hover:bg-indigo-950/40 ${activeTrace?.traceId === t.traceId ? 'bg-indigo-950/60' : ''}`}>
                    <td className="py-2 text-sky-400 font-bold">{t.traceId}</td>
                    <td className="text-slate-300">{t.zoneCode}</td>
                    <td className="text-slate-400">{t.activeDemand}/{t.availableSupply}</td>
                    <td className="text-indigo-300 font-bold">{t.surgeMultiplier}x</td>
                    <td className="text-white font-bold">{t.currency} {t.finalPrice}</td>
                    <td className="text-violet-300">{t.cacheLayer}</td>
                    <td className="text-emerald-400">{t.totalServerMs}ms</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>

        <div className="lg:col-span-5 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
          <div className="flex justify-between items-center gap-2">
            <h2 className="text-base font-bold text-white">Structured JSON Logs (F96)</h2>
            <input type="text" value={logSearch} onChange={(e) => setLogSearch(e.target.value)} placeholder="Search trace / zone..." className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 text-white w-40" />
          </div>
          <div className="space-y-1.5 max-h-60 overflow-y-auto font-mono text-[10px]">
            {filteredLogs.slice(0, 10).map((l, idx) => (
              <div key={idx} className="bg-[#080912] border border-slate-800 p-2 rounded-xl text-slate-300 break-all">
                {JSON.stringify(l)}
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
