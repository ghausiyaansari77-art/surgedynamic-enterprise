import React, {
  useState,
  useEffect,
  useRef,
  useMemo,
  useCallback,
} from 'react';

import L from 'leaflet';
import 'leaflet/dist/leaflet.css';

const API_BASE = (
  import.meta.env.VITE_API_URL || 'http://localhost:8087'
).replace(/\/$/, '');

const DEMO_API_KEY = import.meta.env.VITE_DEMO_API_KEY || '';

const DEMO_TENANT =
  import.meta.env.VITE_DEMO_TENANT || 'QuickRide Mobility';

const DEFAULT_CENTER = [22.7196, 75.8577];

const DEFAULT_THRESHOLDS = {
  normal: 1.0,
  moderate: 1.5,
  high: 2.0,
  extreme: 3.0,
};

const CITY_CONFIG = {
  INDORE: {
    center: [22.7196, 75.8577],
    timezone: 'Asia/Kolkata',
  },
  MUMBAI: {
    center: [19.076, 72.8777],
    timezone: 'Asia/Kolkata',
  },
  BENGALURU: {
    center: [12.9716, 77.5946],
    timezone: 'Asia/Kolkata',
  },
  NEW_YORK: {
    center: [40.7128, -74.006],
    timezone: 'America/New_York',
  },
};

// ======================================================
// SHARED VALIDATION & API UTILITIES
// ======================================================

function validateCoordinates(lat, lng) {
  if (
    String(lat).trim() === '' ||
    String(lng).trim() === ''
  ) {
    return false;
  }

  const latitude = Number(lat);
  const longitude = Number(lng);

  return (
    Number.isFinite(latitude) &&
    Number.isFinite(longitude) &&
    latitude >= -90 &&
    latitude <= 90 &&
    longitude >= -180 &&
    longitude <= 180
  );
}

function validatePolygon(polygon) {
  if (!Array.isArray(polygon) || polygon.length < 3) {
    throw new Error('Polygon requires at least 3 vertices.');
  }

  const points = polygon.map((point) => {
    if (
      !Array.isArray(point) ||
      point.length !== 2 ||
      typeof point[0] !== 'number' ||
      typeof point[1] !== 'number' ||
      !validateCoordinates(point[0], point[1])
    ) {
      throw new Error('Invalid polygon coordinates.');
    }

    return [point[0], point[1]];
  });

  // Remove duplicate closing vertex if present
  if (
    points.length > 3 &&
    points[0][0] === points[points.length - 1][0] &&
    points[0][1] === points[points.length - 1][1]
  ) {
    points.pop();
  }

  const uniquePoints = new Set(
    points.map((point) => point.join(','))
  );

  if (uniquePoints.size < 3) {
    throw new Error('Polygon requires 3 distinct vertices.');
  }

  // Basic zero-area validation
  let area = 0;

  for (let i = 0; i < points.length; i++) {
    const current = points[i];
    const next = points[(i + 1) % points.length];

    area += current[1] * next[0] - next[1] * current[0];
  }

  if (Math.abs(area) < 1e-12) {
    throw new Error('Polygon area cannot be zero.');
  }

  return points;
}

function validateThresholds(values) {
  const { normal, moderate, high, extreme } = values;

  return (
    [normal, moderate, high, extreme].every(
      (value) => Number.isFinite(value) && value >= 0
    ) &&
    normal < moderate &&
    moderate < high &&
    high < extreme
  );
}

function getHeatColor(ratio, thresholds) {
  if (ratio === null || ratio === undefined) {
    return { hex: '#64748b', label: 'Unknown' };
  }

  const value = Number(ratio);

  if (!Number.isFinite(value) || value < 0) {
    return { hex: '#64748b', label: 'Unknown' };
  }

  if (value >= thresholds.extreme) {
    return { hex: '#ef4444', label: 'Extreme' };
  }

  if (value >= thresholds.high) {
    return { hex: '#f97316', label: 'High' };
  }

  if (value >= thresholds.moderate) {
    return { hex: '#eab308', label: 'Moderate' };
  }

  if (value >= thresholds.normal) {
    return { hex: '#3b82f6', label: 'Normal' };
  }

  return { hex: '#22c55e', label: 'Low' };
}

async function apiRequest(path, options = {}) {
  const response = await fetch(`${API_BASE}${path}`, {
    ...options,
    headers: {
      ...(options.body
        ? { 'Content-Type': 'application/json' }
        : {}),
      ...options.headers,
    },
  });

  if (!response.ok) {
    throw new Error(`API request failed: HTTP ${response.status}`);
  }

  if (response.status === 204) {
    return null;
  }

  const contentType = response.headers.get('content-type') || '';

  if (contentType.includes('application/json')) {
    return response.json();
  }

  return response.text();
}

// Safe DOM content: prevents raw HTML injection
function createZoneContent(zone) {
  const container = document.createElement('div');

  container.style.fontFamily = 'monospace';
  container.style.fontSize = '11px';
  container.style.lineHeight = '1.7';
  container.style.minWidth = '190px';

  const updatedAt = zone.updatedAtEpoch
    ? new Date(
        Number(zone.updatedAtEpoch) * 1000
      ).toLocaleTimeString()
    : 'Unavailable';

  const rows = [
    ['Zone', zone.zoneName],
    ['Active Requests', zone.liveDemand],
    ['Available Drivers', zone.liveSupply],
    ['Demand/Supply Ratio', zone.ratio],
    [
      'Current Surge',
      zone.currentSurge != null
        ? `${zone.currentSurge}x`
        : 'N/A',
    ],
    ['Heat Level', zone.heatLevel],
    ['Last Updated', updatedAt],
  ];

  rows.forEach(([label, value]) => {
    const row = document.createElement('div');
    const title = document.createElement('strong');

    title.textContent = `${label}: `;

    row.appendChild(title);
    row.appendChild(
      document.createTextNode(String(value ?? 'N/A'))
    );

    container.appendChild(row);
  });

  return container;
}

// ======================================================
// MAIN GEOSPATIAL INTELLIGENCE COMPONENT
// ======================================================

export default function GeoIntelligenceTab({ onNotify }) {
  const [geoZones, setGeoZones] = useState([]);

  const [selectedCity, setSelectedCity] = useState('INDORE');

  const [lat, setLat] = useState(DEFAULT_CENTER[0]);
  const [lng, setLng] = useState(DEFAULT_CENTER[1]);

  const [geoQuote, setGeoQuote] = useState(null);

  const [sseStatus, setSseStatus] = useState('CONNECTING');

  const [pulseFeed, setPulseFeed] = useState([]);

  const [thresholds, setThresholds] = useState(
    DEFAULT_THRESHOLDS
  );

  const [draftThresholds, setDraftThresholds] = useState(
    DEFAULT_THRESHOLDS
  );

  const [showThresholdEditor, setShowThresholdEditor] =
    useState(false);

  const [lastHeartbeat, setLastHeartbeat] = useState(null);

  const [nowSec, setNowSec] = useState(
    Math.floor(Date.now() / 1000)
  );

  const [newZoneCode, setNewZoneCode] =
    useState('INDORE_IT_PARK');

  const [newZoneName, setNewZoneName] =
    useState('Crystal IT Park');

  const [newPriority, setNewPriority] = useState(85);

  const [newPolygon, setNewPolygon] = useState(
    '[[22.68,75.85],[22.68,75.89],[22.71,75.89],[22.71,75.85]]'
    
  );

   const [drawMode, setDrawMode] = useState(false);
  const [draftPoints, setDraftPoints] = useState([]);
  const [editingZoneCode, setEditingZoneCode] = useState(null);

  // Loading and error states
  const [zonesLoading, setZonesLoading] = useState(true);
  const [quoteLoading, setQuoteLoading] = useState(false);
  const [creatingZone, setCreatingZone] = useState(false);
  const [savingThresholds, setSavingThresholds] = useState(false);
  const [pendingPulse, setPendingPulse] = useState(null);

  const [mapError, setMapError] = useState(false);
  const [quoteError, setQuoteError] = useState('');
  const [zoneError, setZoneError] = useState('');

  // Leaflet references
  const mapBoxRef = useRef(null);
  const mapRef = useRef(null);
  const layerRef = useRef(null);
  const markerRef = useRef(null);
  const tileLayerRef = useRef(null);

  // API and lifecycle references
  const quoteAbortRef = useRef(null);
  const zoneAbortRef = useRef(null);
  const mountedRef = useRef(false);
  const notifyRef = useRef(onNotify);

  const coordinateRef = useRef({
    lat: DEFAULT_CENTER[0],
    lng: DEFAULT_CENTER[1],
  });

  useEffect(() => {
    notifyRef.current = onNotify;
  }, [onNotify]);

  const notify = useCallback((message) => {
    notifyRef.current?.(message);
  }, []);

  useEffect(() => {
    coordinateRef.current = { lat, lng };
  }, [lat, lng]);

  // ======================================================
  // LOAD GEOSPATIAL ZONES
  // ======================================================

  const loadGeoZones = useCallback(async () => {
    zoneAbortRef.current?.abort();

    const controller = new AbortController();
    zoneAbortRef.current = controller;

    setZonesLoading(true);
    setZoneError('');

    try {
      const data = await apiRequest('/api/v1/geo/zones', {
        signal: controller.signal,
      });

      if (!Array.isArray(data)) {
        throw new Error('Invalid zone API response.');
      }

      if (mountedRef.current && !controller.signal.aborted) {
        setGeoZones(data);
      }
    } catch (error) {
      if (
        error.name !== 'AbortError' &&
        mountedRef.current
      ) {
        console.error('Zone loading error:', error);

        setZoneError('Unable to load geospatial zones.');

        notify('Unable to load geospatial zones.');
      }
    } finally {
      if (
        mountedRef.current &&
        zoneAbortRef.current === controller &&
        !controller.signal.aborted
      ) {
        setZonesLoading(false);
      }
    }
  }, [notify]);

  // ======================================================
  // COORDINATE-BASED QUOTE ENGINE
  // ======================================================

  const runCoordinateQuote = useCallback(
    async (targetLat, targetLng) => {
      quoteAbortRef.current?.abort();

      if (!validateCoordinates(targetLat, targetLng)) {
        setQuoteLoading(false);
        setGeoQuote(null);
        setQuoteError('Invalid latitude or longitude.');

        notify('Please enter valid coordinates.');
        return;
      }

      const controller = new AbortController();

      quoteAbortRef.current = controller;

      setQuoteLoading(true);
      setQuoteError('');
      setGeoQuote(null);

      try {
        const data = await apiRequest('/api/v1/surge/quote', {
          method: 'POST',
          signal: controller.signal,
          body: JSON.stringify({
            latitude: Number(targetLat),
            longitude: Number(targetLng),
            distanceKm: 8,
            durationMin: 20,
          }),
        });

        if (
          mountedRef.current &&
          !controller.signal.aborted
        ) {
          setGeoQuote(data);
        }
      } catch (error) {
        if (
          error.name !== 'AbortError' &&
          mountedRef.current
        ) {
          console.error('Coordinate quote error:', error);

          setQuoteError(
            'Unable to resolve zone or calculate fare.'
          );

          notify('Coordinate pricing request failed.');
        }
      } finally {
        if (
          mountedRef.current &&
          quoteAbortRef.current === controller &&
          !controller.signal.aborted
        ) {
          setQuoteLoading(false);
        }
      }
    },
    [notify]
  );

  // ======================================================
  // SSE CONNECTION, HEARTBEAT & AUTO RECONNECTION
  // ======================================================

  useEffect(() => {
    mountedRef.current = true;

    let eventSource = null;
    let retryTimer = null;
    let watchdogTimer = null;
    let disposed = false;

    let retryDelay = 1000;
    let lastActivity = Date.now();

    const initialController = new AbortController();

    const clockTimer = setInterval(() => {
      setNowSec(Math.floor(Date.now() / 1000));
    }, 1000);

    loadGeoZones();

    apiRequest('/api/v1/geo/thresholds', {
      signal: initialController.signal,
    })
      .then((data) => {
        if (!disposed && data) {
          const parsed = {
            normal: Number(data.normal),
            moderate: Number(data.moderate),
            high: Number(data.high),
            extreme: Number(data.extreme),
          };

          if (validateThresholds(parsed)) {
            setThresholds(parsed);
            setDraftThresholds(parsed);
          }
        }
      })
      .catch((error) => {
        if (error.name !== 'AbortError') {
          console.error('Threshold loading error:', error);
        }
      });

    runCoordinateQuote(
      DEFAULT_CENTER[0],
      DEFAULT_CENTER[1]
    );

    const markConnected = () => {
      if (disposed) return;

      lastActivity = Date.now();
      retryDelay = 1000;

      setSseStatus('CONNECTED');

      setLastHeartbeat(
        Math.floor(lastActivity / 1000)
      );
    };

    const scheduleReconnect = () => {
      if (disposed) return;

      eventSource?.close();
      eventSource = null;

      clearTimeout(retryTimer);
      clearInterval(watchdogTimer);

      setSseStatus('RECONNECTING');

      const jitter = Math.floor(Math.random() * 300);

      retryTimer = setTimeout(() => {
        connectSse();
      }, retryDelay + jitter);

      retryDelay = Math.min(retryDelay * 2, 30000);
    };

    function connectSse() {
      if (disposed) return;

      eventSource?.close();

      clearTimeout(retryTimer);
      clearInterval(watchdogTimer);

      setSseStatus('CONNECTING');

      lastActivity = Date.now();

      // Demo authentication only.
      // Production should use secure session cookies
      // or short-lived stream credentials.
      const params = new URLSearchParams({
        tenant: DEMO_TENANT,
      });

      if (DEMO_API_KEY) {
        params.set('apiKey', DEMO_API_KEY);
      }

      eventSource = new EventSource(
        `${API_BASE}/api/v1/geo/stream?${params.toString()}`
      );

      eventSource.onopen = () => {
        markConnected();

        // Reload latest snapshot after reconnect
        loadGeoZones();
      };

      eventSource.addEventListener(
        'CONNECTED',
        markConnected
      );

      eventSource.addEventListener(
        'HEARTBEAT',
        markConnected
      );

      eventSource.addEventListener(
        'MARKET_UPDATE',
        (event) => {
          if (disposed) return;

          try {
            const evt = JSON.parse(event.data);

            if (!evt.zone) {
              return;
            }

            markConnected();

            setPulseFeed((previous) =>
              [evt, ...previous].slice(0, 10)
            );

            setGeoZones((previous) =>
              previous.map((zone) => {
                if (zone.zoneCode !== evt.zone) {
                  return zone;
                }

                // Ignore older market updates
                if (
                  evt.updatedAtEpoch &&
                  zone.updatedAtEpoch &&
                  Number(evt.updatedAtEpoch) <
                    Number(zone.updatedAtEpoch)
                ) {
                  return zone;
                }

                return {
                  ...zone,
                  liveDemand: evt.demand,
                  liveSupply: evt.supply,
                  ratio: evt.ratio,
                  currentSurge: evt.surge,
                  heatLevel: evt.heatLevel,
                  updatedAtEpoch:
                    evt.updatedAtEpoch ||
                    Math.floor(Date.now() / 1000),
                };
              })
            );
          } catch (error) {
            console.error('Invalid SSE event:', error);
          }
        }
      );

      eventSource.onerror = () => {
        scheduleReconnect();
      };

      // Detect silent or dead connections
      watchdogTimer = setInterval(() => {
        if (Date.now() - lastActivity > 35000) {
          scheduleReconnect();
        }
      }, 5000);
    }

    connectSse();

    return () => {
      disposed = true;
      mountedRef.current = false;

      clearInterval(clockTimer);
      clearInterval(watchdogTimer);
      clearTimeout(retryTimer);

      eventSource?.close();

      initialController.abort();
      quoteAbortRef.current?.abort();
      zoneAbortRef.current?.abort();
    };
  }, [loadGeoZones, runCoordinateQuote]);

  // ======================================================
  // REAL OPENSTREETMAP INITIALIZATION
  // ======================================================

  const drawModeRef = useRef(false);
  useEffect(() => { drawModeRef.current = drawMode; }, [drawMode]);

  useEffect(() => {
    if (!mapBoxRef.current || mapRef.current) return;

    const map = L.map(mapBoxRef.current, {
      zoomControl: true,
      minZoom: 3,
      maxZoom: 19,
      preferCanvas: true,
    }).setView(DEFAULT_CENTER, 12);

    mapRef.current = map;

    // FIXED: Standard OpenStreetMap tiles.
    // No CARTO API key requirement.
    const tileLayer = L.tileLayer(
      'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
      {
        attribution:
          '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
        maxZoom: 19,
      }
    );

    tileLayerRef.current = tileLayer;

    tileLayer.on('tileerror', () => {
      setMapError(true);
    });

    tileLayer.on('tileload', () => {
      setMapError(false);
    });

    tileLayer.addTo(map);

    layerRef.current = L.layerGroup().addTo(map);

    // Separate marker from polygon layer
    markerRef.current = L.circleMarker(DEFAULT_CENTER, {
      radius: 8,
      color: '#0f172a',
      fillColor: '#38bdf8',
      fillOpacity: 1,
      weight: 3,
    }).addTo(map);

        if (draftPoints.length > 0) {
      draftPoints.forEach((pt, i) => {
        L.circleMarker(pt, { radius: 6, color: '#f59e0b', fillColor: '#fbbf24', fillOpacity: 1, weight: 2 })
          .bindTooltip(`Vertex #${i + 1}: ${pt[0]}, ${pt[1]}`).addTo(group);
      });
      if (draftPoints.length >= 2) {
        L.polygon(draftPoints, { color: '#fbbf24', fillColor: '#fbbf24', fillOpacity: 0.25, dashArray: '6,6', weight: 2 }).addTo(group);
      }
    }


        map.on('click', (event) => {
      const clickedLat = Number(event.latlng.lat.toFixed(6));
      const clickedLng = Number(event.latlng.lng.toFixed(6));

      if (drawModeRef.current) {
        setDraftPoints((prev) => {
          const next = [...prev, [clickedLat, clickedLng]];
          setNewPolygon(JSON.stringify(next));
          return next;
        });
        return;
      }

      setLat(clickedLat);
      setLng(clickedLng);
      coordinateRef.current = { lat: clickedLat, lng: clickedLng };
      runCoordinateQuote(clickedLat, clickedLng);
    });


    // Fix map resizing when switching dashboard tabs
    const resizeObserver = new ResizeObserver(() => {
      map.invalidateSize({ pan: false });
    });

    resizeObserver.observe(mapBoxRef.current);

    const resizeTimer = setTimeout(() => {
      map.invalidateSize({ pan: false });
    }, 200);

    // React StrictMode and tab switching cleanup
    return () => {
      clearTimeout(resizeTimer);

      resizeObserver.disconnect();

      tileLayer.off();
      map.off();
      map.remove();

      mapRef.current = null;
      layerRef.current = null;
      markerRef.current = null;
      tileLayerRef.current = null;
    };
  }, [runCoordinateQuote]);

  // ======================================================
  // MEMOIZED CITY & ZONE DATA
  // ======================================================

  const cities = useMemo(() => {
    return Array.from(
      new Map(
        geoZones.map((zone) => [
          zone.cityCode,
          zone.cityName || zone.cityCode,
        ])
      ).entries()
    );
  }, [geoZones]);

  const cityZones = useMemo(() => {
    return geoZones.filter(
      (zone) => zone.cityCode === selectedCity
    );
  }, [geoZones, selectedCity]);

  // ======================================================
  // GEOJSON POLYGON CONVERSION
  // ======================================================

  const geoJsonData = useMemo(() => {
    const features = [];

    cityZones.forEach((zone) => {
      try {
        const parsed =
          typeof zone.polygonJson === 'string'
            ? JSON.parse(zone.polygonJson)
            : zone.polygonJson;

        const points = validatePolygon(parsed);

        // Backend format: [latitude, longitude]
        // GeoJSON format: [longitude, latitude]
        const ring = points.map(([latitude, longitude]) => [
          longitude,
          latitude,
        ]);

        // Close GeoJSON polygon ring
        ring.push([...ring[0]]);

        features.push({
          type: 'Feature',
          properties: { ...zone },
          geometry: {
            type: 'Polygon',
            coordinates: [ring],
          },
        });
      } catch (error) {
        console.warn(
          `Skipping invalid polygon: ${zone.zoneCode}`,
          error.message
        );
      }
    });

    return {
      type: 'FeatureCollection',
      features,
    };
  }, [cityZones]);

  // ======================================================
  // FIVE-TIER CHOROPLETH HEATMAP
  // ======================================================

  useEffect(() => {
    if (!mapRef.current || !layerRef.current) return;

    const group = layerRef.current;

    group.clearLayers();

    L.geoJSON(geoJsonData, {
      style: (feature) => {
        const { hex } = getHeatColor(
          feature.properties.ratio,
          thresholds
        );

        return {
          color: hex,
          fillColor: hex,
          fillOpacity: 0.34,
          weight: 2.5,
        };
      },

      onEachFeature: (feature, layer) => {
        const zone = feature.properties;

        const content = createZoneContent(zone);

        layer.bindTooltip(content, {
          sticky: true,
          direction: 'auto',
        });

        layer.bindPopup(content.cloneNode(true));

        layer.on({
          mouseover: () => {
            layer.setStyle({
              weight: 4,
              fillOpacity: 0.5,
            });
          },

          mouseout: () => {
            layer.setStyle({
              weight: 2.5,
              fillOpacity: 0.34,
            });
          },
        });
      },
    }).addTo(group);
  }, [geoJsonData, thresholds]);

  // ======================================================
  // INDEPENDENT LOCATION MARKER UPDATE
  // ======================================================

  useEffect(() => {
    if (!markerRef.current) return;

    if (!validateCoordinates(lat, lng)) return;

    markerRef.current.setLatLng([
      Number(lat),
      Number(lng),
    ]);

    const popup = document.createElement('div');

    popup.textContent = `Selected Location: ${lat}, ${lng}`;

    markerRef.current.bindPopup(popup);
    markerRef.current.bringToFront();
  }, [lat, lng]);

  // ======================================================
  // MULTI-CITY SWITCHING
  // ======================================================

  const handleCitySelect = (cityCode) => {
    setSelectedCity(cityCode);

    const firstZone = geoZones.find(
      (zone) => zone.cityCode === cityCode
    );

    const center = firstZone
      ? [
          Number(firstZone.centerLat),
          Number(firstZone.centerLng),
        ]
      : CITY_CONFIG[cityCode]?.center;

    if (
      !center ||
      !validateCoordinates(center[0], center[1])
    ) {
      notify('City center coordinates are unavailable.');
      return;
    }

    setLat(center[0]);
    setLng(center[1]);

    coordinateRef.current = {
      lat: center[0],
      lng: center[1],
    };

    mapRef.current?.setView(center, 12);

    runCoordinateQuote(center[0], center[1]);
  };

  // ======================================================
  // MANUAL COORDINATE RESOLUTION
  // ======================================================

  const handleResolveLocation = () => {
    if (!validateCoordinates(lat, lng)) {
      notify('Invalid latitude or longitude.');
      return;
    }

    mapRef.current?.setView(
      [Number(lat), Number(lng)],
      13
    );

    runCoordinateQuote(lat, lng);
  };

  // ======================================================
  // LIVE MARKET DEMAND / SUPPLY SIMULATION
  // ======================================================

  const handleMarketPulse = async (
    zoneCode,
    demandDelta,
    supplyDelta
  ) => {
    if (pendingPulse) return;

    setPendingPulse(zoneCode);

    try {
      await apiRequest('/api/v1/geo/pulse', {
        method: 'POST',
        body: JSON.stringify({
          zoneCode,
          demandDelta,
          supplyDelta,
        }),
      });

      if (!mountedRef.current) return;

      // Snapshot refresh if SSE is unavailable
      if (sseStatus !== 'CONNECTED') {
        await loadGeoZones();
      }

      const current = coordinateRef.current;

      await runCoordinateQuote(
        current.lat,
        current.lng
      );
    } catch (error) {
      console.error('Market pulse error:', error);

      notify('Market demand/supply update failed.');
    } finally {
      if (mountedRef.current) {
        setPendingPulse(null);
      }
    }
  };

  // ======================================================
  // HEATMAP THRESHOLD CONFIGURATION
  // ======================================================

  const handleSaveThresholds = async () => {
    const parsed = {
      normal: Number(draftThresholds.normal),
      moderate: Number(draftThresholds.moderate),
      high: Number(draftThresholds.high),
      extreme: Number(draftThresholds.extreme),
    };

    const hasEmptyValue = Object.values(
      draftThresholds
    ).some((value) => String(value).trim() === '');

    if (
      hasEmptyValue ||
      !validateThresholds(parsed)
    ) {
      notify(
        'Thresholds must follow: Normal < Moderate < High < Extreme.'
      );

      return;
    }

    setSavingThresholds(true);

    try {
      await apiRequest('/api/v1/geo/thresholds', {
        method: 'POST',
        body: JSON.stringify(parsed),
      });

      if (!mountedRef.current) return;

      setThresholds(parsed);
      setDraftThresholds(parsed);
      setShowThresholdEditor(false);

      notify('Heatmap thresholds updated successfully.');
    } catch (error) {
      console.error('Threshold update error:', error);

      notify('Unable to save heatmap thresholds.');
    } finally {
      if (mountedRef.current) {
        setSavingThresholds(false);
      }
    }
  };

  // ======================================================
  // CREATE CUSTOM GEOFENCE
  // ======================================================

  const handleCreateGeofence = async (event) => {
    event.preventDefault();

    if (creatingZone) return;

    const zoneCode = newZoneCode.trim().toUpperCase();
    const zoneName = newZoneName.trim();

    if (!/^[A-Z0-9_-]{2,64}$/.test(zoneCode)) {
      notify(
        'Zone code must contain 2–64 letters, numbers, underscores or hyphens.'
      );
      return;
    }

    if (!zoneName || zoneName.length > 120) {
      notify('Please enter a valid zone name.');
      return;
    }

    const priority = Number(newPriority);

    if (
      String(newPriority).trim() === '' ||
      !Number.isSafeInteger(priority) ||
      priority < 0
    ) {
      notify('Priority must be a non-negative integer.');
      return;
    }

    if (
      geoZones.some(
        (zone) =>
          String(zone.zoneCode).toUpperCase() === zoneCode
      )
    ) {
      notify('A geofence with this zone code already exists.');
      return;
    }

    let polygon;

    try {
      polygon = validatePolygon(
        JSON.parse(newPolygon)
      );
    } catch (error) {
      notify(`Invalid polygon: ${error.message}`);
      return;
    }

    // Representative center based on vertex average
    const centerLat = Number(
      (
        polygon.reduce(
          (sum, point) => sum + point[0],
          0
        ) / polygon.length
      ).toFixed(6)
    );

    const centerLng = Number(
      (
        polygon.reduce(
          (sum, point) => sum + point[1],
          0
        ) / polygon.length
      ).toFixed(6)
    );

    const cityName =
      cities.find(
        ([code]) => code === selectedCity
      )?.[1] || selectedCity;

    const cityTimezone =
      cityZones.find((zone) => zone.timezone)?.timezone ||
      CITY_CONFIG[selectedCity]?.timezone ||
      'UTC';

    setCreatingZone(true);

    try {
      await apiRequest('/api/v1/geo/zones', {
        method: 'POST',
        body: JSON.stringify({
          zoneCode,
          cityCode: selectedCity,
          cityName,
          timezone: cityTimezone,
          zoneName,
          centerLat,
          centerLng,
          priority,
          polygonJson: JSON.stringify(polygon),
        }),
      });

      if (!mountedRef.current) return;

      notify(`Geofence "${zoneCode}" successfully created.`);

      setNewZoneCode('');
      setNewZoneName('');

      await loadGeoZones();

      if (mountedRef.current) {
        mapRef.current?.fitBounds(
          L.latLngBounds(polygon),
          {
            padding: [30, 30],
            maxZoom: 15,
          }
        );
      }
    } catch (error) {
      console.error('Geofence creation error:', error);

      notify('Unable to create geofence.');
    } finally {
      if (mountedRef.current) {
        setCreatingZone(false);
      }
    }
  };

  // ======================================================
  // DERIVED UI STATES
  // ======================================================

  const heartbeatAge =
    lastHeartbeat === null
      ? null
      : Math.max(0, nowSec - lastHeartbeat);

  const isStale =
    heartbeatAge !== null && heartbeatAge > 25;

  const cityPulseFeed = pulseFeed.filter((pulse) =>
    cityZones.some(
      (zone) => zone.zoneCode === pulse.zone
    )
  );

  const inputClass =
    'w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white outline-none focus:border-indigo-500';

  // ======================================================
  // DASHBOARD UI
  // ======================================================

  return (
    <div className="space-y-6 text-xs">

      {/* CITY SELECTOR + SSE CONNECTION STATUS */}

      <div className="bg-[#101324] border border-indigo-500/30 rounded-3xl p-5 flex flex-wrap items-center justify-between gap-3">

        <div className="flex flex-wrap items-center gap-2">

          <span className="font-bold text-indigo-300">
            Active City (F50):
          </span>

          {cities.map(([code, name]) => (
            <button
              key={code}
              type="button"
              onClick={() => handleCitySelect(code)}
              className={`px-3.5 py-1.5 rounded-xl font-bold border cursor-pointer transition-colors ${
                selectedCity === code
                  ? 'bg-indigo-500 border-indigo-400 text-white'
                  : 'bg-[#080912] border-slate-700 text-slate-300 hover:border-indigo-400'
              }`}
            >
              {name}
            </button>
          ))}

          {zonesLoading && (
            <span className="text-slate-400 animate-pulse">
              Loading zones...
            </span>
          )}

        </div>

        <div className="flex flex-wrap items-center gap-2">

          {isStale && (
            <span className="bg-amber-500/20 border border-amber-400 text-amber-300 font-mono px-2.5 py-1 rounded-xl">
              STALE DATA ({heartbeatAge}s)
            </span>
          )}

          <span
            className={`font-mono font-bold px-3 py-1.5 rounded-xl border ${
              sseStatus === 'CONNECTED'
                ? 'bg-emerald-500/20 border-emerald-400/40 text-emerald-300'
                : sseStatus === 'RECONNECTING'
                ? 'bg-rose-500/20 border-rose-400/40 text-rose-300'
                : 'bg-amber-500/20 border-amber-400/40 text-amber-300'
            }`}
          >
            {sseStatus === 'CONNECTED' ? '●' : '○'} SSE: {sseStatus}
          </span>

          <button
            type="button"
            onClick={loadGeoZones}
            disabled={zonesLoading}
            className="bg-[#080912] border border-slate-700 text-sky-400 px-3 py-1.5 rounded-xl font-bold cursor-pointer disabled:opacity-50"
          >
            ↻ Refresh
          </button>

        </div>
      </div>

      {/* ZONE API ERROR */}

      {zoneError && (
        <div
          role="alert"
          className="bg-rose-950/40 border border-rose-500/40 rounded-2xl p-4 text-rose-300"
        >
          {zoneError}

          <button
            type="button"
            onClick={loadGeoZones}
            className="ml-3 underline font-bold"
          >
            Retry
          </button>
        </div>
      )}

      {/* MAP + PRICING GRID */}

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">

        {/* LEFT: GEOSPATIAL MAP */}

        <div className="lg:col-span-7 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">

          <div className="flex flex-wrap justify-between items-center gap-2">

            <div>
              <h2 className="text-base font-bold text-white">
                Real-Time Geospatial Intelligence
              </h2>

              <p className="text-slate-400 mt-1">
                5-Tier Choropleth Heatmap & Geofences (F43 & F47)
              </p>
            </div>

            <span className="text-sky-400 font-semibold">
              Hover or click any zone
            </span>

          </div>

          {/* MAP TILE ERROR */}

          {mapError && (
            <div className="bg-amber-500/10 border border-amber-500/30 text-amber-300 p-3 rounded-xl flex items-center justify-between gap-2">

              <span>
                Some map tiles failed to load.
                Check your internet connection.
              </span>

              <button
                type="button"
                onClick={() => {
                  setMapError(false);
                  tileLayerRef.current?.redraw();
                }}
                className="font-bold underline cursor-pointer"
              >
                Retry Map
              </button>

            </div>
          )}

          {/* REAL OPENSTREETMAP */}

          <div
            ref={mapBoxRef}
            className="w-full h-96 rounded-2xl border border-slate-700 z-0 overflow-hidden"
            style={{
              backgroundColor: '#dbe4ea',
              minHeight: '384px',
            }}
          />

          {/* FIVE-TIER LEGEND */}

          <div className="flex flex-wrap items-center justify-between gap-3 bg-[#080912] border border-slate-800 px-3 py-3 rounded-xl text-[11px]">

            <span className="text-emerald-400">
              🟢 Low &lt; {thresholds.normal}
            </span>

            <span className="text-blue-400">
              🔵 Normal {thresholds.normal}–&lt;{thresholds.moderate}
            </span>

            <span className="text-yellow-400">
              🟡 Moderate {thresholds.moderate}–&lt;{thresholds.high}
            </span>

            <span className="text-orange-400">
              🟠 High {thresholds.high}–&lt;{thresholds.extreme}
            </span>

            <span className="text-red-400">
              🔴 Extreme ≥ {thresholds.extreme}
            </span>

            <span className="text-slate-400">
              ⚪ Unknown
            </span>

          </div>

          {/* THRESHOLD EDITOR */}

          <div className="flex justify-end">

            <button
              type="button"
              onClick={() => {
                setDraftThresholds({ ...thresholds });

                setShowThresholdEditor(
                  (previous) => !previous
                );
              }}
              className="text-sky-400 font-bold hover:underline cursor-pointer"
            >
              ⚙ Configure Heatmap Thresholds
            </button>

          </div>

          {showThresholdEditor && (
            <div className="bg-[#080912] border border-indigo-500/30 rounded-2xl p-4 space-y-3">

              <div className="grid grid-cols-2 md:grid-cols-4 gap-3">

                {[
                  ['normal', 'Normal'],
                  ['moderate', 'Moderate'],
                  ['high', 'High'],
                  ['extreme', 'Extreme'],
                ].map(([key, label]) => (
                  <div key={key}>

                    <label
                      htmlFor={`threshold-${key}`}
                      className="block text-slate-400 mb-1"
                    >
                      {label}
                    </label>

                    <input
                      id={`threshold-${key}`}
                      type="number"
                      min="0"
                      step="0.1"
                      value={draftThresholds[key]}
                      onChange={(event) =>
                        setDraftThresholds((previous) => ({
                          ...previous,
                          [key]: event.target.value,
                        }))
                      }
                      className={inputClass}
                    />

                  </div>
                ))}

              </div>

              <div className="flex justify-end gap-2">

                <button
                  type="button"
                  onClick={() => {
                    setDraftThresholds({ ...thresholds });
                    setShowThresholdEditor(false);
                  }}
                  className="bg-slate-800 text-white rounded-xl px-4 py-2 cursor-pointer"
                >
                  Cancel
                </button>

                <button
                  type="button"
                  disabled={savingThresholds}
                  onClick={handleSaveThresholds}
                  className="bg-indigo-600 text-white rounded-xl px-4 py-2 font-bold cursor-pointer disabled:opacity-50"
                >
                  {savingThresholds
                    ? 'Saving...'
                    : 'Save Thresholds'}
                </button>

              </div>

            </div>
          )}

          {/* MANUAL COORDINATE INPUT */}

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2">

            <div>

              <label
                htmlFor="geo-latitude"
                className="block text-slate-400 mb-1"
              >
                Latitude
              </label>

              <input
                id="geo-latitude"
                type="number"
                step="0.000001"
                min="-90"
                max="90"
                value={lat}
                onChange={(event) =>
                  setLat(event.target.value)
                }
                className={`${inputClass} font-mono`}
              />

            </div>

            <div>

              <label
                htmlFor="geo-longitude"
                className="block text-slate-400 mb-1"
              >
                Longitude
              </label>

              <input
                id="geo-longitude"
                type="number"
                step="0.000001"
                min="-180"
                max="180"
                value={lng}
                onChange={(event) =>
                  setLng(event.target.value)
                }
                className={`${inputClass} font-mono`}
              />

            </div>

            <button
              type="button"
              onClick={handleResolveLocation}
              disabled={quoteLoading}
              className="self-end bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black rounded-xl py-2.5 cursor-pointer disabled:opacity-50"
            >
              {quoteLoading
                ? 'Resolving...'
                : 'Resolve & Price'}
            </button>

          </div>

          <div className="text-slate-500 font-mono">
            Active polygons: {geoJsonData.features.length}
            {' • '}
            City zones: {cityZones.length}
          </div>

        </div>

        {/* RIGHT: ZONE RESOLUTION AND LIVE MARKET */}

        <div className="lg:col-span-5 bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">

          <h2 className="text-base font-bold text-white">
            Auto Zone & Overlap Resolution (F44 & F49)
          </h2>

          {/* QUOTE LOADING */}

          {quoteLoading && (
            <div className="bg-[#080912] border border-indigo-500/30 p-5 rounded-2xl text-center">

              <div className="animate-pulse text-sky-400 font-bold">
                Resolving coordinates...
              </div>

              <p className="text-slate-400 mt-2">
                Checking geofences, priorities and pricing rules.
              </p>

            </div>
          )}

          {/* QUOTE ERROR */}

          {quoteError && (
            <div
              role="alert"
              className="bg-rose-950/40 border border-rose-500/30 rounded-2xl p-4 text-rose-300"
            >
              {quoteError}
            </div>
          )}

          {/* RESOLVED ZONE RESULT */}

          {!quoteLoading && geoQuote?.geoResolution && (
            <div className="bg-[#080912] border border-indigo-500/30 p-4 rounded-2xl space-y-3">

              <div className="flex justify-between gap-3">

                <span className="text-slate-400">
                  Winner Zone
                </span>

                <span className="font-bold text-sky-400 text-right">
                  {geoQuote.geoResolution.matchedZoneCode ||
                    'No matched zone'}
                </span>

              </div>

              <div className="flex justify-between gap-3">

                <span className="text-slate-400">
                  Resolution Rule
                </span>

                <span className="font-mono text-indigo-300 text-right break-all">
                  {geoQuote.geoResolution.resolutionMethod ||
                    'N/A'}
                </span>

              </div>

              <div className="flex justify-between gap-3">

                <span className="text-slate-400">
                  Overlapped Polygons
                </span>

                <span className="font-mono text-white text-right break-all">
                  {(
                    geoQuote.geoResolution.overlappedZoneCodes ||
                    []
                  ).join(', ') || 'None'}
                </span>

              </div>

               <div className="flex justify-between"><span className="text-slate-400">Matched Zones</span><span className="font-bold text-emerald-400">{geoQuote.geoResolution.overlappingZonesCount}</span></div>
              <div className="flex justify-between"><span className="text-slate-400">Resolution Reason</span><span className="font-mono text-amber-300">{geoQuote.geoResolution.resolutionReason}</span></div>


              <div className="flex justify-between gap-3">

                <span className="text-slate-400">
                  City Timezone
                </span>

                <span className="font-mono text-violet-300 text-right">
                  {geoQuote.geoResolution.timezone || 'N/A'}
                </span>

              </div>

              <div className="flex justify-between gap-3 border-t border-slate-800 pt-3">

                <span className="text-slate-300 font-bold">
                  Auto Surge & Fare
                </span>

                <span className="text-base font-black text-white text-right">

                  {geoQuote.surgeMultiplier ?? '—'}x
                  {' • '}
                  {geoQuote.financialBreakdown?.currency || ''}
                  {' '}
                  {geoQuote.finalPrice ?? '—'}

                </span>

              </div>

            </div>
          )}

          {!quoteLoading &&
            !quoteError &&
            !geoQuote?.geoResolution && (
              <div className="bg-[#080912] border border-slate-800 p-5 rounded-2xl text-center text-slate-400">
                Select a location on the map to inspect
                its pricing and geofence resolution.
              </div>
            )}

          {/* LIVE DEMAND / SUPPLY TRACKER */}

          <div className="space-y-3">

            <div className="flex items-center justify-between">

              <div className="font-bold text-slate-300">
                Live Zone Demand / Supply Tracker (F45 & F46)
              </div>

              <span className="text-slate-500">
                {cityZones.length} zones
              </span>

            </div>

            {cityZones.length === 0 && !zonesLoading && (
              <div className="text-slate-400 p-3">
                No geofences available for this city.
              </div>
            )}

            {cityZones.map((zone) => {
              const heat = getHeatColor(
                zone.ratio,
                thresholds
              );

              return (
                <div
                  key={zone.zoneCode}
                  className="bg-[#080912] border border-slate-800 px-3 py-3 rounded-xl space-y-2"
                >

                  <div className="flex flex-wrap items-center justify-between gap-2">

                    <div>

                      <div className="font-bold text-white">
                        {zone.zoneCode}
                      </div>

                      <div
                        className="font-mono text-[11px] mt-1"
                        style={{ color: heat.hex }}
                      >
                        ● {heat.label.toUpperCase()}
                        {' • '}
                        Ratio: {zone.ratio ?? 'N/A'}
                      </div>

                    </div>

                    <span
                      className="font-black text-sm"
                      style={{ color: heat.hex }}
                    >
                      {zone.currentSurge ?? '—'}x
                    </span>

                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2">

                    <div className="text-slate-400">
                      Demand: {zone.liveDemand ?? '—'}
                      {' • '}
                      Supply: {zone.liveSupply ?? '—'}
                    </div>

                    <div className="flex gap-1.5">

                      <button
                        type="button"
                        disabled={pendingPulse !== null}
                        onClick={() =>
                          handleMarketPulse(
                            zone.zoneCode,
                            30,
                            0
                          )
                        }
                        className="bg-rose-600 text-white font-bold px-2.5 py-1.5 rounded-lg cursor-pointer disabled:opacity-50"
                      >
                        +30 Dem
                      </button>

                      <button
                        type="button"
                        disabled={pendingPulse !== null}
                        onClick={() =>
                          handleMarketPulse(
                            zone.zoneCode,
                            0,
                            15
                          )
                        }
                        className="bg-indigo-600 text-white font-bold px-2.5 py-1.5 rounded-lg cursor-pointer disabled:opacity-50"
                      >
                        +15 Sup
                      </button>

                    </div>

                  </div>

                  {pendingPulse === zone.zoneCode && (
                    <div className="text-sky-400 animate-pulse">
                      Updating market conditions...
                    </div>
                  )}

                </div>
              );
            })}

          </div>

          {/* LIVE SSE EVENT FEED */}

          <div className="bg-indigo-950/30 border border-indigo-500/30 p-4 rounded-2xl space-y-2">

            <div className="flex items-center justify-between">

              <div className="font-bold text-indigo-300">
                Real-Time SSE Feed (F48)
              </div>

              <span
                className={
                  sseStatus === 'CONNECTED'
                    ? 'text-emerald-400'
                    : 'text-amber-400'
                }
              >
                {sseStatus === 'CONNECTED'
                  ? '● LIVE'
                  : '○ OFFLINE'}
              </span>

            </div>

            {cityPulseFeed.length === 0 && (
              <div className="text-slate-500">
                Waiting for market events...
              </div>
            )}

            {cityPulseFeed.map((pulse, index) => (
              <div
                key={`${pulse.zone}-${pulse.updatedAtEpoch}-${index}`}
                className="bg-[#080912] rounded-lg p-2 font-mono text-[11px] text-slate-300"
              >

                <span className="text-sky-400">
                  {pulse.zone}
                </span>

                {' • '}

                D={pulse.demand} / S={pulse.supply}

                {' → '}

                <span className="text-emerald-400">
                  {pulse.surge}x
                </span>

                {' '}
                ({pulse.heatLevel})

              </div>
            ))}

            <div className="text-slate-500 text-[10px] pt-1">

              Last heartbeat:{' '}

              {heartbeatAge === null
                ? 'Waiting for connection'
                : `${heartbeatAge}s ago`}

            </div>

          </div>

        </div>

      </div>

      {/* CUSTOM GEOFENCE MANAGEMENT */}

            <div className="bg-[#101324] border border-slate-800 rounded-3xl p-6 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-bold text-white">Interactive Geofence Polygon Editor (F41 &amp; F43)</h2>
            <p className="text-slate-400">Draw directly on map or paste GeoJSON / coordinates</p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button type="button" onClick={() => setDrawMode(!drawMode)} className={`px-3 py-1.5 rounded-xl font-bold cursor-pointer ${drawMode ? 'bg-amber-500 text-slate-950' : 'bg-indigo-600 text-white'}`}>
              {drawMode ? 'Done Drawing (Click Map)' : 'Draw Polygon on Map'}
            </button>
            <button type="button" onClick={() => setDraftPoints((p) => { const n = p.slice(0, -1); setNewPolygon(JSON.stringify(n)); return n; })} className="bg-slate-800 text-slate-200 font-bold px-3 py-1.5 rounded-xl cursor-pointer">
              Undo ({draftPoints.length})
            </button>
            <button type="button" onClick={() => { setDraftPoints([]); setEditingZoneCode(null); }} className="bg-slate-800 text-slate-300 font-bold px-3 py-1.5 rounded-xl cursor-pointer">
              Clear
            </button>
            <button type="button" onClick={() => { navigator.clipboard?.writeText(newPolygon); onNotify('GeoJSON coordinates copied!'); }} className="bg-slate-800 text-sky-300 font-bold px-3 py-1.5 rounded-xl cursor-pointer">
              Export GeoJSON
            </button>
          </div>
        </div>

        <form onSubmit={async (e) => {
          e.preventDefault();
          if (!newZoneCode.trim() || !newZoneName.trim()) { onNotify('Zone Code aur Name required!'); return; }
          let poly;
          try { poly = JSON.parse(newPolygon); } catch { onNotify('Invalid JSON'); return; }
          const cLat = Number((poly.reduce((s, p) => s + p[0], 0) / poly.length).toFixed(4));
          const cLng = Number((poly.reduce((s, p) => s + p[1], 0) / poly.length).toFixed(4));
          const cityName = cities.find(([c]) => c === selectedCity)?.[1] || selectedCity;
          const isEdit = Boolean(editingZoneCode);
          const url = isEdit ? `${API_BASE}/api/v1/geo/zones/${editingZoneCode}` : `${API_BASE}/api/v1/geo/zones`;
          const res = await fetch(url, {
            method: isEdit ? 'PUT' : 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
              zoneCode: newZoneCode.trim(), cityCode: selectedCity, cityName,
              timezone: selectedCity === 'NEW_YORK' ? 'America/New_York' : 'Asia/Kolkata',
              defaultCurrency: selectedCity === 'NEW_YORK' ? 'USD' : 'INR',
              zoneName: newZoneName.trim(), centerLat: cLat, centerLng: cLng,
              priority: Number(newPriority), polygonJson: JSON.stringify(poly),
            }),
          });
          const data = await res.json();
          if (res.ok) {
            onNotify(isEdit ? `Updated ${editingZoneCode}!` : `Created ${newZoneCode.toUpperCase()}!`);
            setEditingZoneCode(null); setDraftPoints([]); setDrawMode(false);
            loadGeoZones();
          } else {
            onNotify(`Validation Error: ${data.error}`);
          }
        }} className="grid grid-cols-1 md:grid-cols-5 gap-3 items-end">
          <div><label className="text-slate-400 block mb-1">Zone Code</label><input type="text" disabled={Boolean(editingZoneCode)} value={newZoneCode} onChange={(e) => setNewZoneCode(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" /></div>
          <div><label className="text-slate-400 block mb-1">Zone Name</label><input type="text" value={newZoneName} onChange={(e) => setNewZoneName(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" /></div>
          <div><label className="text-slate-400 block mb-1">Priority</label><input type="number" value={newPriority} onChange={(e) => setNewPriority(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 text-white" /></div>
          <div><label className="text-slate-400 block mb-1">Polygon Vertices (Import/Edit)</label><input type="text" value={newPolygon} onChange={(e) => setNewPolygon(e.target.value)} className="w-full bg-[#080912] border border-slate-700 rounded-xl px-3 py-2 font-mono text-white" /></div>
          <button type="submit" className="bg-gradient-to-r from-indigo-500 to-sky-500 text-white font-black py-2 rounded-xl cursor-pointer">
            {editingZoneCode ? 'Update Geofence' : '+ Save Geofence'}
          </button>
        </form>

        <div className="flex flex-wrap gap-2 pt-2 border-t border-slate-800">
          {cityZones.map((z) => (
            <div key={z.zoneCode} className="bg-[#080912] border border-slate-800 px-3 py-1.5 rounded-xl flex items-center gap-2">
              <span className="font-bold text-slate-200">{z.zoneCode} (P{z.priority})</span>
              <button type="button" onClick={() => { setEditingZoneCode(z.zoneCode); setNewZoneCode(z.zoneCode); setNewZoneName(z.zoneName); setNewPriority(z.priority); setNewPolygon(z.polygonJson); setDraftPoints(JSON.parse(z.polygonJson)); }} className="text-sky-400 hover:underline cursor-pointer">Edit</button>
              <button type="button" onClick={async () => { await fetch(`${API_BASE}/api/v1/geo/zones/${z.zoneCode}`, { method: 'DELETE' }); onNotify(`Deleted ${z.zoneCode}`); loadGeoZones(); }} className="text-rose-400 hover:underline cursor-pointer">Delete</button>
            </div>
          ))}
        </div>
      </div>


    </div>
  );
}