import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function GovernanceReliabilityTab({ onNotify }) {
  const [gov, setGov] = useState(null);
  const [emCap, setEmCap] = useState('');
  const [fairMax, setFairMax] = useState(3.0);
  const [discPct, setDiscPct] = useState(15);
  const [simCurve, setSimCurve] = useState('SIGMOID');
  const [simDemand, setSimDemand] = useState(160);
  const [simRes, setSimRes] = useState(null);
  const [retDays, setRetDays] = useState(90);

  const loadGovernance = async () => {
    const res = await fetch(`${API_BASE}/api/v1/governance/overview`);
    if (res.ok) {
      const data = await res.json();
      setGov(data);
      setFairMax(data.fairnessMaxMultiplier ?? 3.0);
      setDiscPct(data.essentialTripDiscountPct ?? 15);
      setRetDays(data.retentionDays ?? 90);
    }
  };

  useEffect(() => {
    loadGovernance();
  }, []);

  const handleToggleKillSwitch = async () => {
    const next = !gov?.killSwitchActive;
    await fetch(`${API_BASE}/api/v1/governance/kill-switch`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ active: next, reason: next ? 'Emergency surge halt activated by Admin' : 'Nominal' }),
    });
    onNotify(next ? 'EMERGENCY KILL SWITCH ON — All surge forced to 1.0x!' : 'Kill Switch OFF — Dynamic pricing resumed');
    loadGovernance();
  };

  const handleSaveGuardrails = async (e) => {
    e.preventDefault();
    await fetch(`${API_BASE}/api/v1/governance/guardrails`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        emergencySurgeCap: emCap ? Number(emCap) : null,
        fairnessMaxMultiplier: Number(fairMax),
        essentialTripDiscountPct: Number(discPct),
      }),
    });
    onNotify('Fairness & Emergency Surge Cap guardrails updated (F100 & F101)!');
    loadGovernance();
  };

  const handleSimulate = async () => {
    const res = await fetch(`${API_BASE}/api/v1/governance/simulate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ zoneCode: 'INDORE_CENTRAL', curve: simCurve, baseFare: 55, maxCap: 2.6, demand: Number(simDemand), supply: 30 }),
    });
    if (res.ok) setSimRes(await res.json());
  };

  const handleDecideApproval = async (id, approve) => {
    await fetch(`${API_BASE}/api/v1/governance/approvals/${id}/decide`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ approve }),
    });
    onNotify(approve ? `Approval ${id} applied to production!` : `Approval ${id} rejected`);
    loadGovernance();
  };

  const handleRollback = async (zoneCode) => {
    const res = await fetch(`${API_BASE}/api/v1/governance/rollback/${zoneCode}`, { method: 'POST' });
    const d = await res.json();
    onNotify(res.ok ? `Rolled back ${zoneCode} to ${d.restoredTag} (Cap: ${d.maxSurgeCap}x)` : (d.message || 'No earlier snapshot'));
    loadGovernance();
  };

  if (!gov) return <div className="text-slate-400 text-xs p-6">Loading Governance &amp; Reliability Suite...</div>;

  const chain = gov.auditChainIntegrity || {};
  const shadows = Array.isArray(gov.shadowComparisons) ? gov.shadowComparisons : [];
  const approvals = Array.isArray(gov.pendingRuleApprovals) ? gov.pendingRuleApprovals : [];
  const auditRows = Array.isArray(gov.tamperAuditRecords) ? gov.tamperAuditRecords : [];
  return (
    <div className="space-y-6 text-xs">
      {/* Emergency Kill Switch & Top Reliability Banner (F100, F101, F107, F108) */}
      <div className={`p-5 rounded-3xl border flex flex-wrap items-center justify-between gap-4 ${gov.killSwitchActive ? 'bg-rose-950/60 border-rose-500/60' : 'bg-[#101324] border-indigo-500/30'}`}>
        <div>
          <div className="flex items-center gap-2">
            <span className="text-base font-black text-white">Emergency Pricing Kill Switch (F107)</span>
            <span className={`font-mono font-bold px-2.5 py-0.5 rounded-lg ${gov.killSwitchActive ? 'bg-rose-600 text-white' : 'bg-emerald-500/20 text-emerald-300'}`}>
              {gov.killSwitchActive ? 'ACTIVE (1.0x SAFE MODE)' : 'STANDBY (NOMINAL)'}
            </span>
          </div>
          <p className="text-slate-400 mt-1">Immediately overrides faulty or extreme surge multipliers to safe 1.0x baseline across all zones.</p>
        </div>
        <button type="button" onClick={handleToggleKillSwitch} className={`font-black px-5 py-2.5 rounded-xl cursor-pointer ${gov.killSwitchActive ? 'bg-emerald-500 text-slate-950' : 'bg-rose-600 hover:bg-rose-500 text-white'}`}>
          {gov.killSwitchActive ? 'Deactivate Kill Switch' : 'ACTIVATE KILL SWITCH'}
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* Fairness Guardrails & Emergency Surge Caps + Strategy Sandbox Simulator (F100, F101, F102) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <h2 className="text-base font-bold text-white">Fairness Policies &amp; Emergency Caps (F100 &amp; F101)</h2>
          <form onSubmit={handleSaveGuardrails} className="grid grid-cols-3 gap-2.5 items-end">
            <div>
              <label className="text-slate-400 block mb-1">Emergency Cap (x)</label>
              <input type="number" step="0.1" placeholder="None (e.g. 1.5)" value={emCap} onChange={(e) => setEmCap(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
            </div>
            <div>
              <label className="text-slate-400 block mb-1">Fairness Max Cap</label>
              <input type="number" step="0.1" value={fairMax} onChange={(e) => setFairMax(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
            </div>
            <div>
              <label className="text-slate-400 block mb-1">Essential Relief %</label>
              <input type="number" value={discPct} onChange={(e) => setDiscPct(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" />
            </div>
            <button type="submit" className="col-span-3 bg-indigo-500 text-white font-bold py-2 rounded-xl cursor-pointer">Apply Fairness &amp; Emergency Guardrails</button>
          </form>

          <div className="pt-3 border-t border-slate-800 space-y-2.5">
            <div className="font-bold text-slate-300">Pricing Strategy Sandbox Simulator — Dry Run (F102)</div>
            <div className="flex gap-2">
              <select value={simCurve} onChange={(e) => setSimCurve(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 text-white">
                <option value="SIGMOID">SIGMOID</option>
                <option value="EXPONENTIAL">EXPONENTIAL</option>
                <option value="LINEAR">LINEAR</option>
              </select>
              <input type="number" value={simDemand} onChange={(e) => setSimDemand(e.target.value)} className="w-28 bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5 text-white" />
              <button type="button" onClick={handleSimulate} className="bg-sky-500 text-slate-950 font-black px-3.5 py-1.5 rounded-xl cursor-pointer">Simulate Dry-Run</button>
            </div>
            {simRes && (
              <div className="bg-[#080912] border border-sky-500/30 p-3 rounded-xl font-mono text-sky-300">
                [{simRes.sandboxMode}] {simRes.testedCurve} → Multiplier: <b>{simRes.simulatedMultiplier}x</b> • Sample Fare: <b>₹{simRes.simulatedSampleFare}</b>
              </div>
            )}
          </div>
        </div>

        {/* Shadow Pricing V1 vs V2 & A/B Experiments (F103 & F104) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Shadow Pricing V1 vs V2 &amp; A/B Tests (F103–F104)</h2>
            <span className="font-mono text-violet-300">A/B Split: A={gov.abExposureCounts?.CONTROL_A ?? 0} | B={gov.abExposureCounts?.VARIANT_B ?? 0}</span>
          </div>
          <p className="text-slate-400">Customer receives stable V1 price while V2 evaluates silently in background.</p>
          <div className="space-y-2 max-h-52 overflow-y-auto">
            {shadows.length === 0 ? (
              <div className="bg-[#080912] border border-slate-800 p-3 rounded-xl text-slate-400">Calculate any quote in Tab 1 to inspect live V1 vs V2 shadow delta!</div>
            ) : shadows.slice(0, 5).map((s, idx) => (
              <div key={idx} className="bg-[#080912] border border-slate-800 p-3 rounded-xl flex justify-between font-mono text-[11px]">
                <span className="text-slate-300">{s.zoneCode} • Customer V1: <b className="text-emerald-400">{s.customerServedV1Price}</b></span>
                <span className="text-sky-400">Shadow V2: <b>{s.shadowV2Price}</b> (Δ {s.priceDelta >= 0 ? '+' : ''}{s.priceDelta})</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Rule Approval Workflow + Instant Rollback + Tamper-Evident Audit + DR & Privacy (F105, F106, F108, F109, F110) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        <div className="lg:col-span-6 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Rule Approval &amp; Instant Rollback (F105–F106)</h2>
            <button type="button" onClick={() => handleRollback('INDORE_AIRPORT')} className="bg-amber-600 text-white font-bold px-3 py-1.5 rounded-xl cursor-pointer">
              Instant Rollback (INDORE_AIRPORT)
            </button>
          </div>
          {approvals.map((a) => (
            <div key={a.approvalId} className="bg-[#080912] border border-slate-800 p-3.5 rounded-2xl space-y-2">
              <div className="flex justify-between font-bold">
                <span className="text-white">{a.approvalId} • {a.zoneCode} (Cap → {a.proposedMaxCap}x)</span>
                <span className={a.status === 'APPROVED' ? 'text-emerald-400' : a.status === 'REJECTED' ? 'text-rose-400' : 'text-amber-300'}>{a.status}</span>
              </div>
              <div className="text-slate-400">{a.reason}</div>
              {a.status === 'PENDING' && (
                <div className="flex gap-2">
                  <button type="button" onClick={() => handleDecideApproval(a.approvalId, true)} className="bg-emerald-600 text-white font-bold px-3 py-1 rounded-lg cursor-pointer">Approve</button>
                  <button type="button" onClick={() => handleDecideApproval(a.approvalId, false)} className="bg-slate-800 text-slate-300 font-bold px-3 py-1 rounded-lg cursor-pointer">Reject</button>
                </div>
              )}
            </div>
          ))}

          {/* Data Retention & Disaster Recovery (F109 & F110) */}
          <div className="pt-3 border-t border-slate-800 flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <input type="number" value={retDays} onChange={(e) => setRetDays(e.target.value)} className="w-20 bg-[#080912] border border-slate-700 rounded-xl px-2.5 py-1.5 text-white" />
              <button type="button" onClick={async () => { await fetch(`${API_BASE}/api/v1/governance/privacy/retention`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ retentionDays: Number(retDays) }) }); onNotify(`GDPR/Privacy retention sweep set to ${retDays} days (F109)`); loadGovernance(); }} className="bg-slate-800 text-sky-300 font-bold px-3 py-1.5 rounded-xl cursor-pointer">Purge &gt;{retDays}d (F109)</button>
            </div>
            <div className="flex gap-2">
              <button type="button" onClick={async () => { await fetch(`${API_BASE}/api/v1/governance/dr/backup`, { method: 'POST' }); onNotify('DR Point-in-Time Snapshot created (F110)!'); loadGovernance(); }} className="bg-indigo-600 text-white font-bold px-3 py-1.5 rounded-xl cursor-pointer">DR Backup</button>
              <button type="button" onClick={async () => { await fetch(`${API_BASE}/api/v1/governance/dr/restore`, { method: 'POST' }); onNotify('DR Restore executed cleanly (F110)!'); loadGovernance(); }} className="bg-violet-600 text-white font-bold px-3 py-1.5 rounded-xl cursor-pointer">DR Restore</button>
            </div>
          </div>
        </div>

        {/* Tamper-Evident SHA-256 Hash-Chain Audit Trail (F108) */}
        <div className="lg:col-span-6 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-3">
          <div className="flex justify-between items-center">
            <h2 className="text-base font-bold text-white">Tamper-Evident SHA-256 Audit Chain (F108)</h2>
            <span className="bg-emerald-500/20 text-emerald-300 font-mono font-bold px-2.5 py-1 rounded-lg">{chain.status} ({chain.verifiedRecordsCount})</span>
          </div>
          <div className="space-y-1.5 max-h-60 overflow-y-auto font-mono text-[11px]">
            {auditRows.slice().reverse().map((r) => (
              <div key={r.id} className="bg-[#080912] border border-slate-800 p-2.5 rounded-xl space-y-1">
                <div className="flex justify-between text-sky-400 font-bold">
                  <span>#{r.id} {r.actionType} ({r.zoneCode})</span>
                  <span className="text-slate-400">{r.actor}</span>
                </div>
                <div className="text-slate-300">{r.payloadSummary}</div>
                <div className="text-emerald-400 break-all">SHA-256: {r.recordHash}</div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
}
