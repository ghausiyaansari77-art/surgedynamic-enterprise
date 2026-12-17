import React, { useState, useEffect } from 'react';

const API_BASE = import.meta.env.VITE_API_URL || 'http://localhost:8087';

export default function SaasPlatformTab({ onNotify }) {
  const [orgs, setOrgs] = useState([]);
  const [selectedOrgId, setSelectedOrgId] = useState('ORG-QUICKRIDE');
  const [loginEmail, setLoginEmail] = useState('owner@quickride.io');
  const [sessionToken, setSessionToken] = useState('');
  const [activeRole, setActiveRole] = useState('');

  // F28 Registration Form
  const [regCompany, setRegCompany] = useState('');
  const [regOwner, setRegOwner] = useState('');
  const [regEmail, setRegEmail] = useState('');
  const [regVertical, setRegVertical] = useState('BIKE_TAXI');
  const [regPlan, setRegPlan] = useState('PRO');

  // F30-F32 Keys, F35 Policy, F38 Analytics, F40 Team
  const [keys, setKeys] = useState([]);
  const [latestPlainKey, setLatestPlainKey] = useState('');
  const [keyLabel, setKeyLabel] = useState('Production Checkout');
  const [team, setTeam] = useState([]);
  const [memberEmail, setMemberEmail] = useState('');
  const [memberRole, setMemberRole] = useState('ANALYST');
  const [analytics, setAnalytics] = useState(null);
  const [policyCap, setPolicyCap] = useState(3.0);
  const [policyTtl, setPolicyTtl] = useState(300);

  const loadOrgs = async () => {
    const res = await fetch(`${API_BASE}/api/v1/saas/orgs`);
    if (res.ok) setOrgs(await res.json());
  };

  const loginAs = async (orgId, email) => {
    const res = await fetch(`${API_BASE}/api/v1/saas/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ orgId, email }),
    });
    const data = await res.json();
    if (res.ok) {
      setSessionToken(data.sessionToken);
      setActiveRole(data.role);
      loadOrgDetails(orgId, data.sessionToken);
    } else {
      onNotify(`Auth Error: ${data.error}`);
    }
  };

  const loadOrgDetails = async (orgId, tok) => {
    if (!tok) return;
    const h = { Authorization: `Bearer ${tok}` };
    const [kRes, tRes, aRes] = await Promise.all([
      fetch(`${API_BASE}/api/v1/saas/orgs/${orgId}/keys`, { headers: h }),
      fetch(`${API_BASE}/api/v1/saas/orgs/${orgId}/team`, { headers: h }),
      fetch(`${API_BASE}/api/v1/saas/orgs/${orgId}/analytics`, { headers: h }),
    ]);
    if (kRes.ok) setKeys(await kRes.json());
    if (tRes.ok) setTeam(await tRes.json());
    if (aRes.ok) {
      const aData = await aRes.json();
      setAnalytics(aData);
      setPolicyCap(aData.maxSurgeCap);
      setPolicyTtl(aData.quoteTtlSec);
    }
  };

  useEffect(() => {
    loadOrgs();
    loginAs('ORG-QUICKRIDE', 'owner@quickride.io');
  }, []);

  const handleRegister = async (e) => {
    e.preventDefault();
    if (!regCompany.trim() || !regEmail.trim()) return;
    const res = await fetch(`${API_BASE}/api/v1/saas/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        companyName: regCompany, ownerName: regOwner || 'Founder',
        ownerEmail: regEmail, businessVertical: regVertical, planTier: regPlan,
      }),
    });
    const data = await res.json();
    if (res.ok) {
      setSelectedOrgId(data.organization.orgId);
      setLoginEmail(regEmail);
      setSessionToken(data.sessionToken);
      setActiveRole('OWNER');
      setRegCompany(''); setRegEmail('');
      onNotify(`Registered ${data.organization.companyName} (${data.organization.orgId})`);
      loadOrgs();
      loadOrgDetails(data.organization.orgId, data.sessionToken);
    } else {
      onNotify(`Error: ${data.error}`);
    }
  };

  const handleIssueKey = async (e) => {
    e.preventDefault();
    const res = await fetch(`${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/keys`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ label: keyLabel }),
    });
    const data = await res.json();
    if (res.ok) {
      setLatestPlainKey(data.plaintextApiKey);
      onNotify(`New SHA-256 Key issued (${data.credential.keyId})`);
      loadOrgDetails(selectedOrgId, sessionToken);
    } else {
      onNotify(`HTTP ${res.status}: ${data.error}`);
    }
  };

  const handleRotateKey = async (keyId) => {
    const res = await fetch(`${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/keys/${keyId}/rotate`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ graceMinutes: 15 }),
    });
    const data = await res.json();
    if (res.ok) {
      setLatestPlainKey(data.newPlaintextApiKey);
      onNotify(`Zero-Downtime Rotated ${keyId} (15m grace window active)`);
      loadOrgDetails(selectedOrgId, sessionToken);
    } else {
      onNotify(`HTTP ${res.status}: ${data.error}`);
    }
  };

  const handleRevokeKey = async (keyId) => {
    const res = await fetch(`${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/keys/${keyId}/revoke`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${sessionToken}` },
    });
    const data = await res.json();
    if (res.ok) {
      onNotify(`Instantly Revoked ${keyId}`);
      loadOrgDetails(selectedOrgId, sessionToken);
    } else {
      onNotify(`HTTP ${res.status}: ${data.error}`);
    }
  };

  const handleSavePolicyAndPlan = async (newPlan) => {
    const url = newPlan
      ? `${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/subscription`
      : `${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/policy`;
    const body = newPlan ? { planTier: newPlan } : { maxSurgeCap: Number(policyCap), quoteTtlSec: Number(policyTtl) };
    const res = await fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify(body),
    });
    const data = await res.json();
    if (res.ok) {
      onNotify(newPlan ? `Plan upgraded to ${newPlan}` : `Custom tenant policy saved (${policyCap}x cap, ${policyTtl}s TTL)`);
      loadOrgs();
      loadOrgDetails(selectedOrgId, sessionToken);
    } else {
      onNotify(`HTTP ${res.status}: ${data.error}`);
    }
  };

  const handleInviteMember = async (e) => {
    e.preventDefault();
    if (!memberEmail.trim()) return;
    const res = await fetch(`${API_BASE}/api/v1/saas/orgs/${selectedOrgId}/team`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${sessionToken}` },
      body: JSON.stringify({ memberName: memberEmail.split('@')[0], email: memberEmail, role: memberRole }),
    });
    const data = await res.json();
    if (res.ok) {
      setMemberEmail('');
      onNotify(`Team member ${data.email} added as ${data.role}`);
      loadOrgDetails(selectedOrgId, sessionToken);
    } else {
      onNotify(`HTTP ${res.status}: ${data.error}`);
    }
  };

  return (
    <div className="space-y-6 text-xs">
      {/* Tenant Switcher & RBAC Role Auth Bar (F29 + F33 + F34) */}
      <div className="bg-[#101324] border border-indigo-500/30 rounded-3xl p-5 flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2.5">
          <span className="font-bold text-indigo-300">Active Tenant (F33):</span>
          <select value={selectedOrgId} onChange={(e) => { setSelectedOrgId(e.target.value); const o = orgs.find((x) => x.orgId === e.target.value); const em = o?.orgId === 'ORG-QUICKRIDE' ? 'owner@quickride.io' : loginEmail; loginAs(e.target.value, em); }} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white">
            {orgs.map((o) => <option key={o.orgId} value={o.orgId}>{o.companyName} ({o.planTier} • {o.maxSurgeCap}x)</option>)}
          </select>
          <input type="text" value={loginEmail} onChange={(e) => setLoginEmail(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" placeholder="Member email" />
          <button type="button" onClick={() => loginAs(selectedOrgId, loginEmail)} className="bg-indigo-500 text-white font-bold px-3.5 py-2 rounded-xl cursor-pointer">Switch Role / Login</button>
          <button type="button" onClick={() => { setLoginEmail('analyst@quickride.io'); loginAs('ORG-QUICKRIDE', 'analyst@quickride.io'); }} className="bg-slate-800 text-sky-300 font-bold px-3 py-2 rounded-xl cursor-pointer">Test ANALYST RBAC</button>
        </div>
        <span className="bg-violet-500/20 border border-violet-400/40 text-violet-200 font-mono font-bold px-3 py-1.5 rounded-xl">
          Role: {activeRole || 'GUEST'}
        </span>
      </div>

      {/* Tenant-Isolated Analytics Cards (F37 + F38) */}
      {analytics && (
        <div className="grid grid-cols-2 md:grid-cols-4 gap-4">
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl"><div className="text-slate-400">Rate Limit (F36)</div><div className="text-xl font-black text-sky-400 mt-1">{analytics.rateLimitPerSec} req/s</div></div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl"><div className="text-slate-400">Daily Quota (F37)</div><div className="text-xl font-black text-indigo-400 mt-1">{analytics.dailyUsed} / {analytics.dailyQuota}</div></div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl"><div className="text-slate-400">Tenant Avg Latency</div><div className="text-xl font-black text-white mt-1">{analytics.avgLatencyMs} ms</div></div>
          <div className="bg-[#101324] border border-slate-800 p-4 rounded-2xl"><div className="text-slate-400">Policy Cap / TTL</div><div className="text-xl font-black text-violet-400 mt-1">{analytics.maxSurgeCap}x • {analytics.quoteTtlSec}s</div></div>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        {/* SHA-256 API Keys + Zero-Downtime Rotation + Revocation (F30-F32) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <h2 className="text-base font-bold text-white">SHA-256 API Keys, Rotation &amp; Revocation (F30–F32)</h2>
          <form onSubmit={handleIssueKey} className="flex gap-2">
            <input type="text" value={keyLabel} onChange={(e) => setKeyLabel(e.target.value)} className="flex-grow bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" placeholder="Key Label" />
            <button type="submit" className="bg-indigo-500 text-white font-bold px-4 py-2 rounded-xl cursor-pointer">+ Issue Key</button>
          </form>
          {latestPlainKey && (
            <div className="bg-indigo-950/60 border border-indigo-400/40 p-3 rounded-xl font-mono text-[11px] text-sky-300 break-all">
              One-Time Plaintext Key: {latestPlainKey}
            </div>
          )}
          <div className="space-y-2">
            {keys.map((k) => (
              <div key={k.keyId} className="bg-[#080912] border border-slate-800 p-3 rounded-xl flex items-center justify-between gap-2">
                <div>
                  <div className="font-bold text-white">{k.label} ({k.status})</div>
                  <div className="font-mono text-slate-400">{k.keyPrefix}</div>
                </div>
                {k.status !== 'REVOKED' && (
                  <div className="flex gap-1.5">
                    <button type="button" onClick={() => handleRotateKey(k.keyId)} className="bg-violet-600 text-white font-bold px-2.5 py-1 rounded-lg cursor-pointer">Rotate</button>
                    <button type="button" onClick={() => handleRevokeKey(k.keyId)} className="bg-rose-600 text-white font-bold px-2.5 py-1 rounded-lg cursor-pointer">Revoke</button>
                  </div>
                )}
              </div>
            ))}
          </div>
        </div>

        {/* Custom Tenant Policy + Subscription Plans + Team (F35, F39, F40) */}
        <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
          <h2 className="text-base font-bold text-white">Tenant Custom Policy &amp; Subscription (F35 &amp; F39)</h2>
          <div className="grid grid-cols-3 gap-2">
            {['FREE', 'PRO', 'ENTERPRISE'].map((pl) => (
              <button key={pl} type="button" onClick={() => handleSavePolicyAndPlan(pl)} className={`py-2 rounded-xl font-black border cursor-pointer ${analytics?.planTier === pl ? 'bg-indigo-500 border-indigo-400 text-white' : 'bg-[#080912] border-slate-800 text-slate-400'}`}>
                {pl}
              </button>
            ))}
          </div>
          <div className="grid grid-cols-2 gap-2">
            <div><label className="text-slate-400 block mb-1">Tenant Max Surge Cap</label><input type="number" step="0.1" value={policyCap} onChange={(e) => setPolicyCap(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" /></div>
            <div><label className="text-slate-400 block mb-1">Quote Lock TTL (sec)</label><input type="number" value={policyTtl} onChange={(e) => setPolicyTtl(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" /></div>
          </div>
          <button type="button" onClick={() => handleSavePolicyAndPlan(null)} className="w-full bg-violet-600 text-white font-bold py-2 rounded-xl cursor-pointer">Save Tenant Policy</button>

          <div className="pt-3 border-t border-slate-800 space-y-2">
            <div className="font-bold text-white">Organization Team &amp; RBAC Roles (F40)</div>
            <form onSubmit={handleInviteMember} className="flex gap-2">
              <input type="email" placeholder="member@company.com" value={memberEmail} onChange={(e) => setMemberEmail(e.target.value)} className="flex-grow bg-[#080912] border border-slate-700 rounded-xl px-3 py-1.5" />
              <select value={memberRole} onChange={(e) => setMemberRole(e.target.value)} className="bg-[#080912] border border-slate-700 rounded-xl px-2 py-1.5">
                <option value="ADMIN">ADMIN</option>
                <option value="DEVELOPER">DEVELOPER</option>
                <option value="ANALYST">ANALYST</option>
              </select>
              <button type="submit" className="bg-indigo-500 text-white font-bold px-3 py-1.5 rounded-xl cursor-pointer">+ Add</button>
            </form>
            {team.map((m) => (
              <div key={m.email} className="flex justify-between bg-[#080912] px-3 py-2 rounded-xl">
                <span>{m.email}</span>
                <span className="text-sky-400 font-bold">{m.role}</span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Register New B2B Organization (F28) */}
      <form onSubmit={handleRegister} className="bg-[#101324] border border-slate-800 rounded-3xl p-6 grid grid-cols-1 md:grid-cols-5 gap-3 items-end">
        <div><label className="text-slate-400 block mb-1">New Company (F28)</label><input type="text" placeholder="e.g. RapidoJet" value={regCompany} onChange={(e) => setRegCompany(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" /></div>
        <div><label className="text-slate-400 block mb-1">Owner Email</label><input type="email" placeholder="owner@rapidojet.in" value={regEmail} onChange={(e) => setRegEmail(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2" /></div>
        <div><label className="text-slate-400 block mb-1">Vertical</label><select value={regVertical} onChange={(e) => setRegVertical(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2"><option value="BIKE_TAXI">BIKE_TAXI</option><option value="FOOD_DELIVERY">FOOD_DELIVERY</option><option value="COURIER">COURIER</option></select></div>
        <div><label className="text-slate-400 block mb-1">Plan (F39)</label><select value={regPlan} onChange={(e) => setRegPlan(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2"><option value="FREE">FREE</option><option value="PRO">PRO</option><option value="ENTERPRISE">ENTERPRISE</option></select></div>
        <button type="submit" className="bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black py-2 rounded-xl cursor-pointer">+ Register Org</button>
      </form>
    </div>
  );
}
