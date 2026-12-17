import React, { useState, useEffect } from 'react';
import SaasPlatformTab from './SaasPlatformTab';
import GeoIntelligenceTab from './GeoIntelligenceTab';
import PredictiveIntelligenceTab from './PredictiveIntelligenceTab';
import DistributedSystemsTab from './DistributedSystemsTab';
import SecurityGatewayTab from './SecurityGatewayTab';
import ObservabilityDashboardTab from './ObservabilityDashboardTab';
 import GovernanceReliabilityTab from './GovernanceReliabilityTab';
 import DeveloperPortalTab from './DeveloperPortalTab';


const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function App() {
  const [activeTab, setActiveTab] = useState('simulator');
  const [zones, setZones] = useState([]);
  const [apiKeys, setApiKeys] = useState([]);
  const [events, setEvents] = useState([]);
  const [telemetry, setTelemetry] = useState(null);
  const [quoteHistory, setQuoteHistory] = useState([]);

  // Simulator States (F1 - F27)
  const [zoneCode, setZoneCode] = useState('AIRPORT_ZONE');
  const [pricingCurve, setPricingCurve] = useState('SIGMOID');
  const [activeDemand, setActiveDemand] = useState(140);
  const [availableSupply, setAvailableSupply] = useState(30);
  const [distanceKm, setDistanceKm] = useState(12.5);
  const [durationMin, setDurationMin] = useState(28);
  const [weatherCondition, setWeatherCondition] = useState('LIGHT_RAIN');
  const [trafficLevel, setTrafficLevel] = useState('HEAVY');
  const [timeProfile, setTimeProfile] = useState('AUTO_CLOCK');
  const [enableSmoothing, setEnableSmoothing] = useState(true);
  const [businessType, setBusinessType] = useState('BIKE_TAXI');
  const [currency, setCurrency] = useState('INR');
  const [customerRef, setCustomerRef] = useState('CUST-77');
  const [idempotencyKey, setIdempotencyKey] = useState('');
  const [emergencyCapOn, setEmergencyCapOn] = useState(false);
  const [showGuide, setShowGuide] = useState(false);


  const [quoteResult, setQuoteResult] = useState(null);
  const [lockVerification, setLockVerification] = useState(null);
  const [quoteEvents, setQuoteEvents] = useState([]);
  const [quoting, setQuoting] = useState(false);

  // Benchmark & Admin States
  const [iterations, setIterations] = useState(500);
  const [benchResult, setBenchResult] = useState(null);
  const [benchmarking, setBenchmarking] = useState(false);
  const [companyName, setCompanyName] = useState('');
  const [planTier, setPlanTier] = useState('ENTERPRISE');
  const [eventName, setEventName] = useState('');
  const [eventZone, setEventZone] = useState('AIRPORT_ZONE');
  const [eventBoost, setEventBoost] = useState(0.5);
    const [newZone, setNewZone] = useState({
    zoneCode: '', zoneName: '', tenantOrg: 'QuickRide Mobility',
    baseFare: 50, slab1RatePerKm: 13, slab2RatePerKm: 10.5, slab3RatePerKm: 9,
    perMinuteRate: 2.0, freeWaitingMins: 3, waitingRatePerMin: 2.5, minTripFare: 65,
    minMultiplier: 1.0, maxSurgeCap: 2.8,
  });

  const handleCreateZone = async (e) => {
    e.preventDefault();
    if (!newZone.zoneCode.trim() || !newZone.zoneName.trim()) return;
    const res = await fetch(`${API_BASE}/api/v1/surge/zones`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(newZone),
    });
    if (res.ok) {
      setBanner(`Zone "${newZone.zoneCode.toUpperCase()}" saved & hot-reloaded!`);
      setNewZone({ ...newZone, zoneCode: '', zoneName: '' });
      loadAllData();
    }
  };

  const [banner, setBanner] = useState('');

  const loadAllData = async () => {
    try {
      const [zRes, kRes, eRes, tRes, hRes] = await Promise.all([
        fetch(`${API_BASE}/api/v1/surge/zones`),
        fetch(`${API_BASE}/api/v1/surge/keys`),
        fetch(`${API_BASE}/api/v1/surge/events`),
        fetch(`${API_BASE}/api/v1/surge/telemetry`),
        fetch(`${API_BASE}/api/v1/quotes`),
      ]);
      if (zRes.ok) setZones(await zRes.json());
      if (kRes.ok) setApiKeys(await kRes.json());
      if (eRes.ok) setEvents(await eRes.json());
      if (tRes.ok) setTelemetry(await tRes.json());
      if (hRes.ok) setQuoteHistory(await hRes.json());
    } catch (e) {
      console.error(e);
    }
  };

  useEffect(() => { loadAllData(); }, []);

  const fetchQuoteEvents = async (qid, tenant) => {
    if (!qid) return;
    const res = await fetch(`${API_BASE}/api/v1/quotes/${qid}/events`, {
      headers: { 'x-tenant-org': tenant || 'QuickRide Mobility' },
    });
    if (res.ok) setQuoteEvents(await res.json());
  };

  const handleToggleEmergencyCap = async () => {
    const nextState = !emergencyCapOn;
    setEmergencyCapOn(nextState);
    await fetch(`${API_BASE}/api/v1/surge/emergency-cap`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ enabled: nextState, emergencyMaxCap: 2.2 }),
    });
    setBanner(nextState ? 'Emergency Cap (2.2x) ACTIVATED across all zones!' : 'Emergency Cap deactivated.');
  };

  const handleCalculateQuote = async (e) => {
    if (e) e.preventDefault();
    setQuoting(true);
    setLockVerification(null);
    try {
      const activeKey = apiKeys[0]?.apiKey || 'sd_live_enterprise_demo_2026';
      const tenant = zones.find((z) => z.zoneCode === zoneCode)?.tenantOrg || 'QuickRide Mobility';
      const headers = { 'Content-Type': 'application/json', 'x-api-key': activeKey, 'x-tenant-org': tenant };
      if (idempotencyKey.trim()) headers['Idempotency-Key'] = idempotencyKey.trim();

      const res = await fetch(`${API_BASE}/api/v1/surge/quote`, {
        method: 'POST',
        headers,
        body: JSON.stringify({
          zoneCode, pricingCurve, activeDemand: Number(activeDemand), availableSupply: Number(availableSupply),
          distanceKm: Number(distanceKm), durationMin: Number(durationMin), weatherCondition, trafficLevel,
          timeProfile, enableSmoothing, businessType, currency, customerRef: customerRef.trim(),
        }),
      });
      const data = await res.json();
      if (res.status === 409) {
        setBanner(`409 Conflict: ${data.status} (Key "${data.idempotencyKey}" already used with different payload)`);
        return;
      }
      setQuoteResult(data);
      if (data.quoteId) fetchQuoteEvents(data.quoteId, data.tenantOrg || tenant);
      loadAllData();
    } finally { setQuoting(false); }
  };

  const handleVerifyLock = async () => {
    if (!quoteResult?.quoteId) return;
    const tenant = quoteResult.tenantOrg || 'QuickRide Mobility';
    const res = await fetch(`${API_BASE}/api/v1/quotes/${quoteResult.quoteId}`, {
      headers: { 'x-tenant-org': tenant },
    });
    const data = await res.json();
    setLockVerification({
      ...data,
      message: `Status: ${data.status}${data.lockedPrice != null ? ` • ${data.currency} ${data.lockedPrice}` : ''}`,
    });
    fetchQuoteEvents(quoteResult.quoteId, tenant);
  };

  const handleRedeemQuote = async () => {
    if (!quoteResult?.quoteId) return;
    const tenant = quoteResult.tenantOrg || 'QuickRide Mobility';
    const res = await fetch(`${API_BASE}/api/v1/quotes/${quoteResult.quoteId}/redeem`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-tenant-org': tenant },
      body: JSON.stringify({ customerRef: customerRef.trim() }),
    });
    const data = await res.json();
    setLockVerification({
      ...data,
      remainingSeconds: 0,
      message: data.redeemed ? `REDEEMED (HTTP ${res.status})` : `Blocked: ${data.status} (HTTP ${res.status})`,
    });
    fetchQuoteEvents(quoteResult.quoteId, tenant);
    loadAllData();
  };

  const handleCancelQuote = async () => {
    if (!quoteResult?.quoteId) return;
    const tenant = quoteResult.tenantOrg || 'QuickRide Mobility';
    const res = await fetch(`${API_BASE}/api/v1/quotes/${quoteResult.quoteId}/cancel`, {
      method: 'POST',
      headers: { 'x-tenant-org': tenant },
    });
    const data = await res.json();
    setLockVerification({
      ...data,
      remainingSeconds: 0,
      message: data.cancelled ? `CANCELLED (HTTP ${res.status})` : `Blocked: ${data.status} (HTTP ${res.status})`,
    });
    fetchQuoteEvents(quoteResult.quoteId, tenant);
    loadAllData();
  };

  const handleRunBenchmark = async () => {
    setBenchmarking(true);
    try {
      const res = await fetch(`${API_BASE}/api/v1/surge/benchmark`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ iterations: Number(iterations), zoneCode }),
      });
      setBenchResult(await res.json());
    } finally { setBenchmarking(false); }
  };

  const handleCreateEvent = async (e) => {
    e.preventDefault();
    if (!eventName.trim()) return;
    const res = await fetch(`${API_BASE}/api/v1/surge/events`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ eventName, zoneCode: eventZone, boostMultiplier: Number(eventBoost), durationHours: 3 }),
    });
    if (res.ok) { setBanner(`Live Event "${eventName}" activated!`); setEventName(''); loadAllData(); }
  };

  const handleGenerateKey = async (e) => {
    e.preventDefault();
    if (!companyName.trim()) return;
    const res = await fetch(`${API_BASE}/api/v1/surge/keys`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ companyName, planTier }),
    });
    if (res.ok) { setBanner(`API Key issued for ${companyName}`); setCompanyName(''); loadAllData(); }
  };

  return (
    <div className="min-h-screen bg-[#080912] text-slate-100 p-4 md:p-8 font-sans">
      <div className="max-w-6xl mx-auto space-y-6">
        <header className="bg-[#101324] border border-indigo-500/25 rounded-3xl p-6 flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div>
            <div className="flex flex-wrap items-center gap-3">
              <span className="bg-gradient-to-r from-indigo-500 to-violet-600 text-white text-[11px] font-black tracking-wider px-3 py-1 rounded-full uppercase">
                Platform v2.4 • 120 Capabilities
              </span>
              <h1 className="text-2xl sm:text-3xl font-black tracking-tight text-white">
                SurgeDynamic <span className="text-sky-400">Enterprise</span>
              </h1>
            </div>
            <p className="text-slate-400 text-xs mt-1.5">
              Real-Time Dynamic Pricing • Geospatial Intelligence • Predictive AI • Zero-Trust API Governance
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2.5 text-xs">
            <button onClick={handleToggleEmergencyCap} className={`px-3.5 py-2 rounded-xl font-bold border cursor-pointer ${emergencyCapOn ? 'bg-rose-500/25 border-rose-400 text-rose-200' : 'bg-[#080912] border-slate-700 text-slate-300'}`}>
              {emergencyCapOn ? 'Emergency Cap ON (2.2x)' : 'Emergency Cap: OFF'}
            </button>
                <button type="button" onClick={() => setShowGuide(!showGuide)} className="px-3.5 py-2 rounded-xl font-bold border border-indigo-500/40 bg-[#080912] text-indigo-300 hover:text-white cursor-pointer">
              {showGuide ? '✕ Hide Guide' : 'ℹ️ How It Works'}
            </button>

            <div className="bg-[#080912] border border-sky-500/30 px-3.5 py-2 rounded-xl">
              <span className="text-sky-400 font-mono font-bold">{telemetry?.avgExecutionLatencyMs ?? 0.24} ms</span>
            </div>
          </div>
        </header>

       {showGuide && (

                <section className="bg-gradient-to-r from-indigo-950/70 via-[#12162d] to-violet-950/70 border border-indigo-500/30 rounded-3xl p-4 grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
          <div className="bg-[#080912]/70 border border-indigo-500/20 p-3.5 rounded-2xl">
            <div className="font-bold text-sky-400">1. Real-World Problem</div>
            <p className="text-slate-300 mt-1">Startups ko peak hours ya barish mein fair price badhana hota hai, par Uber/Zomato jaisa real-time engine banana mehenga hai.</p>
          </div>
          <div className="bg-[#080912]/70 border border-violet-500/20 p-3.5 rounded-2xl">
            <div className="font-bold text-violet-300">2. Pluggable API + Atomic Lock</div>
            <p className="text-slate-300 mt-1">API Key se Demand, Supply, Weather bhejein — engine surge price, 5-min Redis/DB lock, aur idempotent checkout deta hai.</p>
          </div>
          <div className="bg-[#080912]/70 border border-sky-500/20 p-3.5 rounded-2xl">
            <div className="font-bold text-indigo-300">3. Live Controls (F1–F27)</div>
            <p className="text-slate-300 mt-1">Neeche sliders, Strategy, Currency, Idempotency-Key, aur Verify / Redeem / Cancel buttons se poora flow test karein.</p>
          </div>
        </section>
        )}


        <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
            <div className="text-xs text-slate-400">Active City Zones</div>
            <div className="text-2xl font-black text-white mt-1">{telemetry?.activeZonesCount ?? zones.length}</div>
          </div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
            <div className="text-xs text-slate-400">Client Startups (Keys)</div>
            <div className="text-2xl font-black text-indigo-400 mt-1">{telemetry?.activeTenantsCount ?? apiKeys.length}</div>
          </div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
            <div className="text-xs text-slate-400">Live Quotes Served</div>
            <div className="text-2xl font-black text-sky-400 mt-1">{telemetry?.totalQuotesAudited ?? 0}</div>
          </div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl">
            <div className="text-xs text-slate-400">Avg Surge Multiplier</div>
            <div className="text-2xl font-black text-violet-400 mt-1">{telemetry?.avgSurgeMultiplier ?? 1.45}x</div>
          </div>
        </div>

        {banner && (
          <div className="bg-indigo-950/80 border border-indigo-400/40 text-indigo-200 text-xs px-4 py-2.5 rounded-2xl flex justify-between">
            <span>{banner}</span>
            <button onClick={() => setBanner('')} className="text-sky-400 font-bold cursor-pointer">✕</button>
          </div>
        )}

        <div className="flex flex-wrap gap-2 bg-[#101324] border border-slate-800 p-2 rounded-2xl">
                    {[
            { id: 'simulator', label: 'Pricing & Quote Lock' },
            { id: 'events', label: 'Events & API Keys' },
            { id: 'benchmark', label: 'Latency Benchmark' },
            { id: 'audit', label: 'Quote Ledger' },
            { id: 'saas', label: 'Tenant & RBAC' },
            { id: 'geo', label: 'Geospatial Heatmap' },
            { id: 'predictive', label: 'Predictive AI' },
            { id: 'distributed', label: 'Distributed Scale' },
            { id: 'security', label: 'Security & Gateway' },
            { id: 'observability', label: 'Observability & SLA' },
            { id: 'governance', label: 'Governance & Kill Switch' },
            { id: 'developer', label: 'Developer Portal & SDKs' },
          ].map((t) => (

            <button key={t.id} onClick={() => setActiveTab(t.id)} className={`px-4 py-2.5 rounded-xl text-xs font-extrabold cursor-pointer ${activeTab === t.id ? 'bg-gradient-to-r from-indigo-500 to-violet-600 text-white' : 'text-slate-400 hover:text-white'}`}>
              {t.label}
            </button>
          ))}
        </div>

        {activeTab === 'simulator' && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            <form onSubmit={handleCalculateQuote} className="lg:col-span-7 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-xs text-slate-400 mb-1">Zone Rule (F6)</label>
                  <select value={zoneCode} onChange={(e) => setZoneCode(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-xs text-white">
                    {zones.map((z) => (
                      <option key={z.zoneCode} value={z.zoneCode}>{z.zoneName} (Base ₹{z.baseFare} • Max {z.maxSurgeCap}x)</option>
                    ))}
                  </select>
                </div>
                <div>
                  <label className="block text-xs text-slate-400 mb-1">Peak Hour Window (F7)</label>
                  <select value={timeProfile} onChange={(e) => setTimeProfile(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-xs text-white">
                    <option value="AUTO_CLOCK">Auto Clock (Asia/Kolkata)</option>
                    <option value="MORNING_RUSH">Morning Rush (+0.20x)</option>
                    <option value="EVENING_PEAK">Evening Peak (+0.30x)</option>
                    <option value="WEEKEND">Weekend (+0.25x)</option>
                    <option value="HOLIDAY">Holiday (+0.35x)</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="bg-[#080912] border border-slate-800 p-3.5 rounded-2xl">
                  <div className="flex justify-between text-xs mb-1"><span className="text-slate-400">Demand</span><span className="text-rose-400 font-bold">{activeDemand}</span></div>
                  <input type="range" min="0" max="500" value={activeDemand} onChange={(e) => setActiveDemand(e.target.value)} className="w-full accent-indigo-500" />
                </div>
                <div className="bg-[#080912] border border-slate-800 p-3.5 rounded-2xl">
                  <div className="flex justify-between text-xs mb-1"><span className="text-slate-400">Supply</span><span className="text-sky-400 font-bold">{availableSupply}</span></div>
                  <input type="range" min="0" max="200" value={availableSupply} onChange={(e) => setAvailableSupply(e.target.value)} className="w-full accent-sky-400" />
                </div>
              </div>

              <div className="grid grid-cols-3 gap-3">
                <div><label className="block text-xs text-slate-400 mb-1">Distance (km)</label><input type="number" step="0.5" value={distanceKm} onChange={(e) => setDistanceKm(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-xs text-white" /></div>
                <div><label className="block text-xs text-slate-400 mb-1">Duration (min)</label><input type="number" value={durationMin} onChange={(e) => setDurationMin(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-xs text-white" /></div>
                <div><label className="block text-xs text-slate-400 mb-1">Curve (F1)</label>
                  <select value={pricingCurve} onChange={(e) => setPricingCurve(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-2.5 py-2 text-xs text-white">
                    <option value="SIGMOID">SIGMOID</option>
                    <option value="EXPONENTIAL">EXPONENTIAL</option>
                    <option value="LINEAR">LINEAR</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3 text-xs">
                <div>
                  <label className="block text-slate-400 mb-1">Weather (F2)</label>
                  <select value={weatherCondition} onChange={(e) => setWeatherCondition(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
                    <option value="CLEAR">CLEAR</option>
                    <option value="LIGHT_RAIN">LIGHT_RAIN</option>
                    <option value="HEAVY_RAIN">HEAVY_RAIN</option>
                    <option value="STORM">STORM</option>
                  </select>
                </div>
                <div>
                  <label className="block text-slate-400 mb-1">Traffic (F3)</label>
                  <select value={trafficLevel} onChange={(e) => setTrafficLevel(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
                    <option value="LOW">LOW</option>
                    <option value="MODERATE">MODERATE</option>
                    <option value="HEAVY">HEAVY</option>
                    <option value="SEVERE">SEVERE</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3 text-xs">
                <div>
                  <label className="block text-slate-400 mb-1">Business Strategy (F13)</label>
                  <select value={businessType} onChange={(e) => setBusinessType(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
                    <option value="BIKE_TAXI">BIKE_TAXI</option>
                    <option value="FOOD_DELIVERY">FOOD_DELIVERY</option>
                    <option value="COURIER">COURIER</option>
                    <option value="LOGISTICS">LOGISTICS</option>
                  </select>
                </div>
                <div>
                  <label className="block text-slate-400 mb-1">Currency (F15)</label>
                  <select value={currency} onChange={(e) => setCurrency(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
                    <option value="INR">INR (2 dec)</option>
                    <option value="USD">USD (2 dec)</option>
                    <option value="EUR">EUR (2 dec)</option>
                    <option value="JPY">JPY (0 dec)</option>
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                <div>
                  <label className="block text-slate-400 mb-1">Customer Ref (F26 Binding)</label>
                  <input type="text" placeholder="e.g. CUST-77" value={customerRef} onChange={(e) => setCustomerRef(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
                </div>
                <div>
                  <div className="flex justify-between text-slate-400 mb-1">
                    <span>Idempotency-Key (F22)</span>
                    <button type="button" onClick={() => setIdempotencyKey('req-' + Math.floor(1000 + Math.random() * 9000))} className="text-sky-400 hover:underline cursor-pointer">+ New Key</button>
                  </div>
                  <input type="text" placeholder="e.g. booking-req-101" value={idempotencyKey} onChange={(e) => setIdempotencyKey(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 font-mono text-white" />
                </div>
              </div>

              <label className="flex items-center justify-between bg-[#080912] border border-indigo-500/30 px-4 py-2.5 rounded-2xl text-xs cursor-pointer">
                <span className="font-bold text-indigo-300">EMA + Hysteresis Surge Smoothing (F10)</span>
                <input type="checkbox" checked={enableSmoothing} onChange={(e) => setEnableSmoothing(e.target.checked)} className="w-4 h-4 accent-indigo-500 cursor-pointer" />
              </label>

              <button type="submit" disabled={quoting} className="w-full bg-gradient-to-r from-indigo-500 via-violet-500 to-sky-500 text-white font-black text-sm py-3 rounded-2xl shadow-lg cursor-pointer">
                {quoting ? 'Executing Kernel...' : '⚡ Calculate Intelligent Surge Quote'}
              </button>
            </form>

            {/* Output Card */}
            <div className="lg:col-span-5 bg-[#101324] border border-slate-800 rounded-3xl p-6 flex flex-col justify-between">
              {!quoteResult ? (
                <div className="my-auto text-center space-y-2 py-12 text-xs text-slate-400">
                  <div className="text-3xl">⚡</div>
                  <div className="font-bold text-slate-200">Click Calculate to Run F1–F27 Pipeline</div>
                  <p>Test Idempotency Replay, Atomic Redeem, Cancel, and Lifecycle Event Audit!</p>
                </div>
              ) : quoteResult.serviceAvailable === false ? (
                <div className="my-auto bg-rose-950/40 border border-rose-500/40 p-5 rounded-2xl space-y-2 text-xs">
                  <div className="font-black text-rose-300 text-sm">{quoteResult.availabilityStatus}</div>
                  <p className="text-slate-200">{quoteResult.message}</p>
                </div>
              ) : (
                <div className="space-y-4 text-xs">
                  <div className="flex justify-between items-start">
                    <div>
                      <span className="text-slate-400">Smoothed Applied Surge</span>
                      <div className="text-4xl font-black text-sky-400">{quoteResult.surgeMultiplier}x</div>
                      <div className="text-[11px] text-slate-400 mt-0.5">
                        Raw: <strong className="text-rose-400">{quoteResult.rawUncappedMultiplier}x</strong> • Cap: <strong className="text-indigo-300">{quoteResult.effectiveMaxCap}x ({quoteResult.capEnforcedBy})</strong>
                      </div>
                    </div>
                    <span className="bg-indigo-500/20 border border-indigo-400/40 text-indigo-300 font-mono font-bold px-2.5 py-1 rounded-full">
                      {quoteResult.executionTimeMs} ms
                    </span>
                  </div>

                  <div className="grid grid-cols-2 gap-3 bg-[#080912] border border-slate-800 p-3.5 rounded-2xl">
                    <div><span className="text-slate-400">Subtotal</span><div className="text-base font-bold">{quoteResult.financialBreakdown?.currency || currency} {quoteResult.basePrice}</div></div>
                    <div><span className="text-sky-300">Grand Total</span><div className="text-2xl font-black text-white">{quoteResult.financialBreakdown?.currency || currency} {quoteResult.finalPrice}</div></div>
                  </div>

                  {quoteResult.financialBreakdown && (
                    <div className="bg-[#080912] border border-slate-800 p-3.5 rounded-2xl space-y-1.5">
                      <div className="flex justify-between font-bold text-slate-300">
                        <span>Explainable Receipt ({quoteResult.businessType})</span>
                        <span className="font-mono text-sky-400">{quoteResult.policyVersion}</span>
                      </div>
                      <div className="flex justify-between text-slate-400"><span>After Surge / Min</span><span>{quoteResult.financialBreakdown.fareAfterMin}</span></div>
                      <div className="flex justify-between text-slate-400"><span>Fee + Tax ({quoteResult.financialBreakdown.taxRatePercent}%)</span><span>{quoteResult.financialBreakdown.platformFee} + {quoteResult.financialBreakdown.taxAmount}</span></div>
                      <div className="flex flex-wrap gap-1 pt-1">
                        {(quoteResult.financialBreakdown.appliedReasons || []).map((r) => (
                          <span key={r} className="bg-indigo-500/20 text-indigo-300 font-mono text-[10px] px-2 py-0.5 rounded">{r}</span>
                        ))}
                      </div>
                    </div>
                  )}

                  <div className="bg-indigo-950/50 border border-indigo-500/30 p-3.5 rounded-2xl space-y-2">
                    <div className="flex justify-between items-center">
                      <span className="text-indigo-300 font-bold">Price Lock</span>
                      <span className="font-mono text-[11px] text-white">{quoteResult.quoteId}</span>
                    </div>
                    <div className="grid grid-cols-3 gap-2">
                      <button type="button" onClick={handleVerifyLock} className="bg-indigo-500 hover:bg-indigo-400 text-white font-bold py-1.5 rounded-xl cursor-pointer">Verify</button>
                      <button type="button" onClick={handleRedeemQuote} className="bg-violet-600 hover:bg-violet-500 text-white font-bold py-1.5 rounded-xl cursor-pointer">Redeem</button>
                      <button type="button" onClick={handleCancelQuote} className="bg-slate-800 hover:bg-slate-700 text-slate-200 font-bold py-1.5 rounded-xl cursor-pointer">Cancel</button>
                    </div>
                    {lockVerification && <div className="text-sky-300">{lockVerification.message}</div>}
                    {quoteResult.idempotentReplay !== undefined && idempotencyKey.trim() !== '' && (
                      <div className="text-[11px] font-mono text-indigo-300">
                        {quoteResult.idempotentReplay ? 'Idempotent Replay (Duplicate Prevented)' : 'Fresh Quote Stored for Key'}
                      </div>
                    )}
                    {quoteEvents.length > 0 && (
                      <div className="pt-2 border-t border-indigo-500/20 space-y-1">
                        <div className="text-[11px] font-bold text-slate-300">Quote Lifecycle Events (F27)</div>
                        {quoteEvents.map((ev) => (
                          <div key={ev.id} className="flex justify-between text-[11px] font-mono text-slate-400">
                            <span className="text-sky-400">{ev.eventType}</span>
                            <span>{ev.detail}</span>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
          </div>
        )}

        {activeTab === 'events' && (
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 text-xs">
            <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
              <h2 className="text-base font-bold text-white">Schedule Event Surge (F8)</h2>
              <form onSubmit={handleCreateEvent} className="space-y-2.5">
                <input type="text" placeholder="Event Name" value={eventName} onChange={(e) => setEventName(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3.5 py-2" />
                <div className="grid grid-cols-2 gap-2">
                  <select value={eventZone} onChange={(e) => setEventZone(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2">
                    {zones.map((z) => <option key={z.zoneCode} value={z.zoneCode}>{z.zoneName}</option>)}
                  </select>
                  <input type="number" step="0.05" value={eventBoost} onChange={(e) => setEventBoost(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" />
                </div>
                <button type="submit" className="w-full bg-indigo-500 text-white font-black py-2.5 rounded-xl cursor-pointer">+ Activate Event</button>
              </form>
              {events.map((ev) => (
                <div key={ev.id} className="bg-[#080912] border border-slate-800 p-3 rounded-xl flex justify-between">
                  <div><div className="font-bold">{ev.eventName}</div><div className="text-slate-400">{ev.zoneCode}</div></div>
                  <span className="text-sky-400 font-black">+{ev.boostMultiplier}x</span>
                </div>
              ))}
            </div>

            <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
              <h2 className="text-base font-bold text-white">Client API Keys &amp; Caps (F9)</h2>
              <form onSubmit={handleGenerateKey} className="flex gap-2">
                <input type="text" placeholder="Startup Name" value={companyName} onChange={(e) => setCompanyName(e.target.value)} className="flex-grow bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" />
                <select value={planTier} onChange={(e) => setPlanTier(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-2 py-2">
                  <option value="STARTER">STARTER</option>
                  <option value="ENTERPRISE">ENTERPRISE</option>
                </select>
                <button type="submit" className="bg-violet-600 text-white font-bold px-3.5 py-2 rounded-xl cursor-pointer">+ Issue</button>
              </form>
              {apiKeys.map((k) => (
                <div key={k.id} className="bg-[#080912] border border-slate-800 p-3 rounded-xl flex justify-between">
                  <div><div className="font-bold">{k.companyName}</div><div className="font-mono text-sky-400">{k.apiKey}</div></div>
                  <div className="text-right"><span className="text-indigo-300 font-bold">{k.planTier}</span><div>Max: {k.tenantMaxCap}x</div></div>
                </div>
              ))}
            </div>
        
                      <div className="lg:col-span-2 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
              <h2 className="text-base font-bold text-white">Add / Hot-Reload City Geofence Rule (F6)</h2>
              <form onSubmit={handleCreateZone} className="grid grid-cols-1 md:grid-cols-5 gap-2.5">
                <input type="text" placeholder="Zone Code (METRO_1)" value={newZone.zoneCode} onChange={(e) => setNewZone({ ...newZone, zoneCode: e.target.value })} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
                <input type="text" placeholder="Zone Display Name" value={newZone.zoneName} onChange={(e) => setNewZone({ ...newZone, zoneName: e.target.value })} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
                <input type="number" placeholder="Base Fare (₹)" value={newZone.baseFare} onChange={(e) => setNewZone({ ...newZone, baseFare: Number(e.target.value) })} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
                <input type="number" step="0.1" placeholder="Max Surge Cap" value={newZone.maxSurgeCap} onChange={(e) => setNewZone({ ...newZone, maxSurgeCap: Number(e.target.value) })} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
                <button type="submit" className="bg-indigo-500 hover:bg-indigo-400 text-white font-black py-2 rounded-xl cursor-pointer">+ Save Zone</button>
              </form>
            </div>
             </div>

        )}

        {activeTab === 'benchmark' && (
          <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
            <div className="flex justify-between items-center">
              <h2 className="text-base font-bold">Sub-50ms Stress Benchmark</h2>
              <div className="flex gap-2">
                <select value={iterations} onChange={(e) => setIterations(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-xs">
                  <option value={100}>100 Requests</option>
                  <option value={500}>500 Requests</option>
                  <option value={1500}>1,500 Requests</option>
                </select>
                <button onClick={handleRunBenchmark} disabled={benchmarking} className="bg-indigo-500 text-white font-bold text-xs px-4 py-2 rounded-xl cursor-pointer">
                  {benchmarking ? 'Running...' : 'Run Benchmark'}
                </button>
              </div>
            </div>
            {benchResult && (
              <div className="grid grid-cols-2 md:grid-cols-4 gap-3 text-xs">
                <div className="bg-[#080912] p-4 rounded-2xl"><div className="text-slate-400">P50</div><div className="text-xl font-black text-sky-400">{benchResult.p50LatencyMs} ms</div></div>
                <div className="bg-[#080912] p-4 rounded-2xl"><div className="text-slate-400">P99</div><div className="text-xl font-black text-violet-400">{benchResult.p99LatencyMs} ms</div></div>
                <div className="bg-[#080912] p-4 rounded-2xl"><div className="text-slate-400">Throughput</div><div className="text-xl font-black text-white">{benchResult.throughputRequestsPerSec} req/s</div></div>
                <div className="bg-[#080912] p-4 rounded-2xl"><div className="text-slate-400">SLA (&lt;50ms)</div><div className="text-xl font-black text-sky-400">{benchResult.slaPassed ? 'PASSED' : 'BREACH'}</div></div>
              </div>
            )}
          </div>
        )}

        {activeTab === 'audit' && (
          <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-2 text-xs">
            <h2 className="text-base font-bold mb-3">Locked Quote History (F24)</h2>
            {quoteHistory.map((q) => (
              <div key={q.quoteId} className="grid grid-cols-5 gap-2 bg-[#080912] p-3 rounded-xl">
                <span className="font-mono text-indigo-300">{q.quoteId}</span>
                <span className="text-violet-400 font-bold">{q.appliedMultiplier}x</span>
                <span className="font-bold">{q.currency} {q.lockedPrice}</span>
                <span className="text-sky-400 font-bold">{q.status}</span>
                <span className="font-mono text-slate-400">{q.policyVersion}</span>
              </div>
            ))}
          </div>
        )}
        {activeTab === 'saas' && <SaasPlatformTab onNotify={setBanner} />}
        {activeTab === 'geo' && <GeoIntelligenceTab onNotify={setBanner} />}
        {activeTab === 'predictive' && <PredictiveIntelligenceTab onNotify={setBanner} />}
        {activeTab === 'distributed' && <DistributedSystemsTab onNotify={setBanner} />}
        {activeTab === 'security' && <SecurityGatewayTab onNotify={setBanner} />}
        {activeTab === 'observability' && <ObservabilityDashboardTab onNotify={setBanner} />}
        {activeTab === 'governance' && <GovernanceReliabilityTab onNotify={setBanner} />}
        {activeTab === 'developer' && <DeveloperPortalTab onNotify={setBanner} />}
      </div>
    </div>
  );
}
