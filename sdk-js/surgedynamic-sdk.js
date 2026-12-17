export class SurgeDynamicClient {
  constructor({ apiKey, baseUrl = 'http://localhost:8087', env = 'PRODUCTION' }) {
    this.apiKey = apiKey;
    this.baseUrl = baseUrl;
    this.env = env;
  }

  async calculateQuote({ zoneCode, activeDemand, availableSupply, distanceKm = 8.0, durationMin = 18.0 }) {
    const res = await fetch(`${this.baseUrl}/api/v2/surge/quote`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-API-Key': this.apiKey,
        'X-Environment': this.env,
      },
      body: JSON.stringify({ zoneCode, activeDemand, availableSupply, distanceKm, durationMin }),
    });
    if (!res.ok) throw new Error(`SurgeDynamic API Error ${res.status}`);
    return res.json();
  }

  async redeemQuote({ quoteId, tenantOrg = 'QuickRide Mobility', customerRef, tripFingerprint }) {
    const res = await fetch(`${this.baseUrl}/api/v1/quotes/${quoteId}/redeem`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-API-Key': this.apiKey },
      body: JSON.stringify({ tenantOrg, customerRef, tripFingerprint }),
    });
    return res.json();
  }
}
