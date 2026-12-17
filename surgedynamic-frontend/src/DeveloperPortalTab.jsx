import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function DeveloperPortalTab({ onNotify }) {
  const [portal, setPortal] = useState(null);
  const [openApi, setOpenApi] = useState(null);
  const [pgEnv, setPgEnv] = useState('SANDBOX');
  const [pgVersion, setPgVersion] = useState('v2');
  const [pgZone, setPgZone] = useState('INDORE_CENTRAL');
  const [pgDemand, setPgDemand] = useState(145);
  const [pgSupply, setPgSupply] = useState(30);
  const [pgResponse, setPgResponse] = useState(null);
  const [sdkLang, setSdkLang] = useState('JAVA');
  const [whUrl, setWhUrl] = useState('https://quickride.io');

  const loadDevPortal = async () => {
    const [pRes, oRes] = await Promise.all([
      fetch(`${API_BASE}/api/v1/developer/portal`),
      fetch(`${API_BASE}/api/v1/developer/openapi.json`),
    ]);
    if (pRes.ok) setPortal(await pRes.json());
    if (oRes.ok) setOpenApi(await oRes.json());
  };

  useEffect(() => {
    loadDevPortal();
  }, []);

  const handleRunPlayground = async (e) => {
    e.preventDefault();
    const url = pgVersion === 'v2' ? `${API_BASE}/api/v2/surge/quote` : `${API_BASE}/api/v1/surge/quote`;
    const res = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-API-Key': 'sd_live_enterprise_demo_2026',
        'X-Environment': pgEnv,
      },
      body: JSON.stringify({ zoneCode: pgZone, activeDemand: Number(pgDemand), availableSupply: Number(pgSupply), distanceKm: 8.5, durationMin: 20 }),
    });
    const data = await res.json();
    setPgResponse({ status: res.status, version: pgVersion, env: pgEnv, body: data });
    onNotify(`Playground ${pgVersion.toUpperCase()} (${pgEnv}) returned HTTP ${res.status}!`);
  };

  const handleDispatchWebhook = async (simulateFailure) => {
    const res = await fetch(`${API_BASE}/api/v1/developer/webhooks/dispatch`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tenantOrg: 'QuickRide Mobility', targetUrl: whUrl, eventType: 'quote.created', simulateFailure }),
    });
    if (res.ok) {
      onNotify(simulateFailure ? 'Simulated 504 timeout — click Retry to recover!' : 'Webhook delivered (HTTP 200)!');
      loadDevPortal();
    }
  };

  const handleRetryWebhook = async (deliveryId) => {
    const res = await fetch(`${API_BASE}/api/v1/developer/webhooks/${deliveryId}/retry`, { method: 'POST' });
    if (res.ok) {
      onNotify(`Retried ${deliveryId} → DELIVERED (HTTP 200)!`);
      loadDevPortal();
    }
  };

  if (!portal) return <div className="text-slate-400 text-xs p-6">Loading Developer Platform &amp; SDKs...</div>;

  const components = Array.isArray(portal.statusComponents) ? portal.statusComponents : [];
  const changelog = Array.isArray(portal.changelog) ? portal.changelog : [];
  const deliveries = Array.isArray(portal.webhookDeliveries) ? portal.webhookDeliveries : [];
  const paths = openApi?.paths ? Object.entries(openApi.paths) : [];
  return (
    <div className="space-y-6 text-xs">
      {/* API Status Banner (F120) */}
      <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
        {components.map((c) => (
          <div key={c.component} className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
            <div className="flex justify-between items-center">
              <span className="text-emerald-400 font-mono font-bold">● {c.status}</span>
              <span className="text-slate-400 font-mono">{c.uptime30d}</span>
            </div>
            <div className="text-white font-bold mt-1.5">{c.component}</div>
          </div>
        ))}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Interactive API Playground + Sandbox + V1/V2 Versioning (F112, F113, F118) */}
        <div className="lg:col-span-6 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Interactive API Playground &amp; Sandbox (F112, F113, F118)</h2>
            <span className="font-mono text-sky-400">OpenAPI {openApi?.openapi || '3.1.0'}</span>
          </div>

          <form onSubmit={handleRunPlayground} className="grid grid-cols-2 sm:grid-cols-5 gap-2 items-end">
            <div>
              <label className="text-slate-400 block mb-1">API Version</label>
              <select value={pgVersion} onChange={(e) => setPgVersion(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-2.5 py-2 text-white">
                <option value="v2">V2 (Enriched)</option>
                <option value="v1">V1 (Stable)</option>
              </select>
            </div>
            <div>
              <label className="text-slate-400 block mb-1">Environment</label>
              <select value={pgEnv} onChange={(e) => setPgEnv(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-2.5 py-2 text-white">
                <option value="SANDBOX">SANDBOX</option>
                <option value="PRODUCTION">PRODUCTION</option>
              </select>
            </div>
            <div>
              <label className="text-slate-400 block mb-1">Zone</label>
              <input type="text" value={pgZone} onChange={(e) => setPgZone(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-2.5 py-2 text-white" />
            </div>
            <div>
              <label className="text-slate-400 block mb-1">Demand / Sup</label>
              <div className="flex gap-1">
                <input type="number" value={pgDemand} onChange={(e) => setPgDemand(e.target.value)} className="w-1/2 bg-[#080912] border border-slate-700 rounded-xl px-2 py-2 text-white" />
                <input type="number" value={pgSupply} onChange={(e) => setPgSupply(e.target.value)} className="w-1/2 bg-[#080912] border border-slate-700 rounded-xl px-2 py-2 text-white" />
              </div>
            </div>
            <button type="submit" className="bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black py-2 rounded-xl cursor-pointer">
              Send Request
            </button>
          </form>

          {pgResponse && (
            <pre className="bg-[#080912] border border-indigo-500/30 p-3.5 rounded-2xl font-mono text-[11px] text-emerald-300 max-h-48 overflow-auto">
              {JSON.stringify(pgResponse.body, null, 2)}
            </pre>
          )}

          {/* OpenAPI 3.1 Endpoints Explorer (F111) */}
          <div className="pt-2 border-t border-slate-800 space-y-1.5">
            <div className="font-bold text-slate-300">OpenAPI 3.1 Registered Endpoints (F111)</div>
            {paths.map(([path, methods]) => {
              const method = Object.keys(methods)[0];
              return (
                <div key={path} className="bg-[#080912] border border-slate-800 px-3 py-1.5 rounded-xl flex justify-between font-mono text-[11px]">
                  <span><b className="text-sky-400 uppercase mr-2">{method}</b><span className="text-white">{path}</span></span>
                  <span className="text-slate-400 truncate ml-2">{methods[method]?.summary}</span>
                </div>
              );
            })}
          </div>
        </div>

        {/* Java & JS SDKs + Integration Quickstart + Changelog (F114, F115, F119, F120) */}
        <div className="lg:col-span-6 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Official SDKs &amp; Integration Quickstart (F114, F115, F119)</h2>
            <div className="flex gap-1.5">
              <button type="button" onClick={() => setSdkLang('JAVA')} className={`px-3 py-1 rounded-lg font-bold cursor-pointer ${sdkLang === 'JAVA' ? 'bg-indigo-500 text-white' : 'bg-[#080912] text-slate-400'}`}>Java SDK</button>
              <button type="button" onClick={() => setSdkLang('JS')} className={`px-3 py-1 rounded-lg font-bold cursor-pointer ${sdkLang === 'JS' ? 'bg-indigo-500 text-white' : 'bg-[#080912] text-slate-400'}`}>JavaScript SDK</button>
            </div>
          </div>

          <div className="relative">
            <pre className="bg-[#080912] border border-slate-800 p-4 rounded-2xl font-mono text-[11px] text-sky-300 overflow-x-auto">
              {sdkLang === 'JAVA' ? portal.javaSdkSnippet : portal.jsSdkSnippet}
            </pre>
            <button type="button" onClick={() => { navigator.clipboard?.writeText(sdkLang === 'JAVA' ? portal.javaSdkSnippet : portal.jsSdkSnippet); onNotify(`${sdkLang} SDK snippet copied!`); }} className="absolute top-2.5 right-2.5 bg-slate-800 text-white font-bold px-2.5 py-1 rounded-lg cursor-pointer">
              Copy SDK
            </button>
          </div>

          <div className="space-y-1.5">
            <div className="font-bold text-slate-300">API Release Changelog (F120)</div>
            {changelog.map((ch) => (
              <div key={ch.version} className="bg-[#080912] border border-slate-800 p-2.5 rounded-xl text-[11px]">
                <span className="font-mono font-bold text-indigo-400 mr-2">{ch.version} ({ch.date})</span>
                <span className="text-slate-300">{ch.highlights}</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Outbound Webhook Integration + Retry & Delivery Logs (F116 & F117) */}
      <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
        <div className="flex flex-wrap justify-between items-center gap-2">
          <div>
            <h2 className="text-base font-bold text-white">Outbound Webhooks &amp; Retry Delivery Logs (F116 &amp; F117)</h2>
            <p className="text-slate-400">Signed with HMAC-SHA256 (X-SurgeDynamic-Signature) with automatic &amp; manual retry</p>
          </div>
          <div className="flex flex-wrap gap-2">
            <input type="text" value={whUrl} onChange={(e) => setWhUrl(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 font-mono text-white w-64" />
            <button type="button" onClick={() => handleDispatchWebhook(false)} className="bg-emerald-600 text-white font-bold px-3.5 py-1.5 rounded-xl cursor-pointer">Send Test Event (200)</button>
            <button type="button" onClick={() => handleDispatchWebhook(true)} className="bg-rose-600 text-white font-bold px-3.5 py-1.5 rounded-xl cursor-pointer">Simulate Timeout (504)</button>
          </div>
        </div>

        <div className="space-y-2 max-h-52 overflow-y-auto">
          {deliveries.map((d) => (
            <div key={d.deliveryId} className="bg-[#080912] border border-slate-800 p-3 rounded-2xl flex flex-wrap justify-between items-center gap-2 font-mono text-[11px]">
              <div>
                <span className="text-sky-400 font-bold">{d.deliveryId}</span> • <span className="text-white">{d.eventType}</span> → <span className="text-slate-400">{d.targetUrl}</span>
                <div className="text-slate-500 text-[10px] mt-0.5">{d.hmacSignature}</div>
              </div>
              <div className="flex items-center gap-2">
                <span className={`px-2.5 py-0.5 rounded font-bold ${d.status === 'DELIVERED' ? 'bg-emerald-500/20 text-emerald-300' : 'bg-rose-500/20 text-rose-300'}`}>
                  {d.status} (HTTP {d.httpStatus} • Try #{d.attemptCount})
                </span>
                {d.status !== 'DELIVERED' && (
                  <button type="button" onClick={() => handleRetryWebhook(d.deliveryId)} className="bg-amber-500 text-slate-950 font-black px-3 py-1 rounded-lg cursor-pointer">
                    Retry Now
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
