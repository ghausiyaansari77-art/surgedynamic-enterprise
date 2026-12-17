import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function PredictiveIntelligenceTab({ onNotify }) {
  const [zoneCode, setZoneCode] = useState('INDORE_CENTRAL');
  const [currentDemand, setCurrentDemand] = useState(110);
  const [currentSupply, setCurrentSupply] = useState(35);
  const [weather, setWeather] = useState('CLEAR');
  const [forecast, setForecast] = useState(null);
  const [recommendations, setRecommendations] = useState([]);
  const [actualObs, setActualObs] = useState(130);

  const loadPredictiveData = async (z = zoneCode, d = currentDemand, s = currentSupply, w = weather) => {
    const [fRes, rRes] = await Promise.all([
      fetch(`${API_BASE}/api/v1/predictive/forecast?zoneCode=${z}&currentDemand=${d}&currentSupply=${s}&weather=${w}`),
      fetch(`${API_BASE}/api/v1/predictive/recommendations?zoneCode=${z}`),
    ]);
    if (fRes.ok) setForecast(await fRes.json());
    if (rRes.ok) setRecommendations(await rRes.json());
  };

  useEffect(() => {
    loadPredictiveData();
  }, [zoneCode, currentDemand, currentSupply, weather]);

  const handleLogObservation = async (e) => {
    e.preventDefault();
    const pred15 = forecast?.demandForecast?.next15Min || 120;
    const res = await fetch(`${API_BASE}/api/v1/predictive/observe`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode, predictedDemand: pred15, actualDemand: Number(actualObs), actualSupply: Number(currentSupply) }),
    });
    if (res.ok) {
      onNotify(`Logged observed actual demand (${actualObs}) — MAE & RMSE updated!`);
      loadPredictiveData();
    }
  };

  const handleGenerateRec = async () => {
    const res = await fetch(`${API_BASE}/api/v1/predictive/recommendations/generate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode, tenantOrg: 'QuickRide Mobility', observedDemand: Number(currentDemand), observedSupply: Number(currentSupply) }),
    });
    if (res.ok) {
      onNotify('New pricing recommendation generated (Pending Tenant Approval)!');
      loadPredictiveData();
    }
  };

  const handleReviewRec = async (recId, approve) => {
    const res = await fetch(`${API_BASE}/api/v1/predictive/recommendations/${recId}/review`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ approve, reviewer: 'owner@quickride.io' }),
    });
    if (res.ok) {
      onNotify(approve ? `Approved ${recId} — Production rule updated!` : `Rejected ${recId}`);
      loadPredictiveData();
    }
  };

  return (
    <div className="space-y-6 text-xs">
      {/* Control Bar (F52, F54, F56) */}
      <div className="bg-[#101324] border border-indigo-500/30 rounded-3xl p-5 grid grid-cols-1 md:grid-cols-5 gap-3 items-end">
        <div>
          <label className="text-slate-400 block mb-1">Target Zone (F51)</label>
          <select value={zoneCode} onChange={(e) => setZoneCode(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
            <option value="INDORE_CENTRAL">INDORE_CENTRAL</option>
            <option value="INDORE_AIRPORT">INDORE_AIRPORT</option>
            <option value="AIRPORT_ZONE">AIRPORT_ZONE</option>
            <option value="MUMBAI_BKC">MUMBAI_BKC</option>
            <option value="MANHATTAN_BUSINESS">MANHATTAN_BUSINESS</option>
          </select>
        </div>
        <div>
          <label className="text-slate-400 block mb-1">Current Demand</label>
          <input type="number" value={currentDemand} onChange={(e) => setCurrentDemand(Number(e.target.value))} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
        </div>
        <div>
          <label className="text-slate-400 block mb-1">Current Supply</label>
          <input type="number" value={currentSupply} onChange={(e) => setCurrentSupply(Number(e.target.value))} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
        </div>
        <div>
          <label className="text-slate-400 block mb-1">Weather Forecast (F56)</label>
          <select value={weather} onChange={(e) => setWeather(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
            <option value="CLEAR">CLEAR (1.0x)</option>
            <option value="LIGHT_RAIN">LIGHT_RAIN (+12%)</option>
            <option value="HEAVY_RAIN">HEAVY_RAIN (+22%)</option>
            <option value="STORM">STORM (+35%)</option>
          </select>
        </div>
        <button type="button" onClick={() => setCurrentDemand(500)} className="bg-rose-600 hover:bg-rose-500 text-white font-black py-2 rounded-xl cursor-pointer">
          Simulate 500 Spike (F54)
        </button>
      </div>

      {forecast && (
        <>
          {/* Anomaly Alert Banner (F54) + Data Source Transparency */}
          <div className={`p-4 rounded-2xl border flex flex-wrap items-center justify-between gap-2 ${
            forecast.anomalyAlert?.detected
              ? 'bg-rose-950/60 border-rose-500/50 text-rose-200'
              : 'bg-[#101324] border-slate-800 text-slate-300'
          }`}>
            <div>
              <span className="font-black mr-2">[{forecast.anomalyAlert?.severity} • Z={forecast.anomalyAlert?.zScore}]</span>
              <span>{forecast.anomalyAlert?.message}</span>
            </div>
            <span className="font-mono text-[11px] bg-[#080912] border border-slate-700 px-2.5 py-1 rounded-lg text-sky-300">
              {forecast.dataSourceLabel}
            </span>
          </div>

          {/* 15m / 30m / 60m Demand & Supply Forecasts + Predictive Surge Range (F52, F53, F55, F57) */}
          <div className="grid grid-cols-1 md:grid-cols-4 gap-4">
            <div className="bg-[#101324] border border-slate-800 p-5 rounded-3xl">
              <div className="text-slate-400">Next 15 Minutes (F52/F53)</div>
              <div className="text-2xl font-black text-sky-400 mt-1">{forecast.demandForecast.next15Min} req</div>
              <div className="text-slate-400 mt-1">Expected Supply: {forecast.supplyForecast.next15Min} drivers</div>
            </div>
            <div className="bg-[#101324] border border-slate-800 p-5 rounded-3xl">
              <div className="text-slate-400">Next 30 Minutes (F52/F53)</div>
              <div className="text-2xl font-black text-indigo-400 mt-1">{forecast.demandForecast.next30Min} req</div>
              <div className="text-slate-400 mt-1">Expected Supply: {forecast.supplyForecast.next30Min} drivers</div>
            </div>
            <div className="bg-[#101324] border border-slate-800 p-5 rounded-3xl">
              <div className="text-slate-400">Next 60 Minutes (F52/F53)</div>
              <div className="text-2xl font-black text-violet-400 mt-1">{forecast.demandForecast.next60Min} req</div>
              <div className="text-slate-400 mt-1">Expected Supply: {forecast.supplyForecast.next60Min} drivers</div>
            </div>
            <div className="bg-indigo-950/50 border border-indigo-500/30 p-5 rounded-3xl">
              <div className="text-indigo-300 font-bold">Predictive Surge Range (F55)</div>
              <div className="text-2xl font-black text-white mt-1">
                {forecast.predictiveSurgeRange.minExpectedSurge}x – {forecast.predictiveSurgeRange.maxExpectedSurge}x
              </div>
              <div className="text-slate-400 mt-1">Event Boost: +{forecast.predictiveSurgeRange.activeEventBoost}x</div>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Forecast Accuracy MAE/RMSE + Seasonal Patterns (F58 & F59) */}
            <div className="lg:col-span-5 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
              <h2 className="text-base font-bold text-white">Forecast Accuracy &amp; Seasonal Trends (F58 &amp; F59)</h2>
              <div className="grid grid-cols-3 gap-2 text-center">
                <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">MAE</div><div className="text-lg font-black text-sky-400">{forecast.forecastAccuracy.mae}</div></div>
                <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">RMSE</div><div className="text-lg font-black text-violet-400">{forecast.forecastAccuracy.rmse}</div></div>
                <div className="bg-[#080912] p-3 rounded-2xl"><div className="text-slate-400">Accuracy</div><div className="text-lg font-black text-emerald-400">{forecast.forecastAccuracy.accuracyPercent}%</div></div>
              </div>

              <div className="bg-[#080912] border border-slate-800 p-3.5 rounded-2xl space-y-1.5">
                <div className="font-bold text-slate-300">Seasonal &amp; Weekly Patterns (F58)</div>
                <div className="flex justify-between text-slate-400"><span>Weekday Peak Lift</span><span className="text-white font-mono">{forecast.seasonalPatterns.weekdayPeakMultiplier}x</span></div>
                <div className="flex justify-between text-slate-400"><span>Weekend Evening Lift</span><span className="text-white font-mono">{forecast.seasonalPatterns.weekendEveningMultiplier}x</span></div>
                <div className="flex justify-between text-slate-400"><span>Festive Seasonal Lift</span><span className="text-sky-400 font-mono">{forecast.seasonalPatterns.festiveSeasonalLift}</span></div>
              </div>

              <form onSubmit={handleLogObservation} className="flex gap-2">
                <input type="number" value={actualObs} onChange={(e) => setActualObs(e.target.value)} className="flex-grow bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" placeholder="Observed actual demand" />
                <button type="submit" className="bg-indigo-500 text-white font-bold px-3.5 py-2 rounded-xl cursor-pointer">+ Log Actual (F59)</button>
              </form>
            </div>

            {/* Human-in-the-Loop Pricing Recommendation Engine (F60) */}
            <div className="lg:col-span-7 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="text-base font-bold text-white">AI Pricing Recommendation Engine (F60)</h2>
                  <p className="text-slate-400">Never auto-modifies rules — requires explicit tenant approval</p>
                </div>
                <button type="button" onClick={handleGenerateRec} className="bg-violet-600 hover:bg-violet-500 text-white font-bold px-3.5 py-2 rounded-xl cursor-pointer">
                  + Generate Suggestion
                </button>
              </div>

              <div className="space-y-3">
                {recommendations.map((r) => (
                  <div key={r.recommendationId} className="bg-[#080912] border border-slate-800 p-4 rounded-2xl space-y-2">
                    <div className="flex justify-between items-start gap-2">
                      <div>
                        <div className="font-bold text-white">{r.title} <span className="font-mono text-sky-400">({r.recommendationId})</span></div>
                        <p className="text-slate-400 mt-0.5">{r.rationale}</p>
                      </div>
                      <span className={`font-mono font-bold px-2.5 py-1 rounded-lg ${
                        r.status === 'APPROVED' ? 'bg-emerald-500/20 text-emerald-300' :
                        r.status === 'REJECTED' ? 'bg-rose-500/20 text-rose-300' :
                        'bg-amber-500/20 text-amber-300'
                      }`}>{r.status}</span>
                    </div>
                    <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-800">
                      <span className="font-mono text-slate-300">
                        Max Cap: {r.currentMaxCap}x → {r.recommendedMaxCap}x • Base Fare: ₹{r.currentBaseFare} → ₹{r.recommendedBaseFare}
                      </span>
                      {r.status === 'PENDING_APPROVAL' && (
                        <div className="flex gap-2">
                          <button type="button" onClick={() => handleReviewRec(r.recommendationId, true)} className="bg-emerald-600 text-white font-bold px-3 py-1 rounded-lg cursor-pointer">Approve &amp; Apply</button>
                          <button type="button" onClick={() => handleReviewRec(r.recommendationId, false)} className="bg-slate-800 text-slate-300 font-bold px-3 py-1 rounded-lg cursor-pointer">Reject</button>
                        </div>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
