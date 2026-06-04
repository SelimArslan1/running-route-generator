import { useState, useCallback, useEffect } from 'react';
import { MapContainer, TileLayer, Marker, Polyline, useMapEvents } from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import './App.css';

const API_BASE = '/api/v1/routes';

// Custom marker icons
const createIcon = (color) => L.divIcon({
  className: 'custom-marker',
  html: `<div style="
    width: 18px; height: 18px;
    background: ${color};
    border: 3px solid white;
    border-radius: 50%;
    box-shadow: 0 0 12px ${color}88, 0 2px 8px rgba(0,0,0,0.4);
  "></div>`,
  iconSize: [24, 24],
  iconAnchor: [12, 12],
});

const startIcon = createIcon('#10b981');
const endIcon = createIcon('#ef4444');

// Map click handler component
function MapClickHandler({ onClick }) {
  useMapEvents({
    click(e) {
      onClick(e.latlng);
    },
  });
  return null;
}

function App() {
  const [mode, setMode] = useState('p2p'); // 'p2p' or 'loop'
  const [startPoint, setStartPoint] = useState(null);
  const [endPoint, setEndPoint] = useState(null);
  const [route, setRoute] = useState(null);
  const [routeStats, setRouteStats] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  const [targetDistance, setTargetDistance] = useState(5);
  const [speedKmH, setSpeedKmH] = useState(5);
  const [paceMinKm, setPaceMinKm] = useState(12);
  const [googleMapsUrl, setGoogleMapsUrl] = useState(null);

  const handleSpeedChange = (val) => {
    const speed = parseFloat(val);
    setSpeedKmH(speed || '');
    if (speed > 0) {
      setPaceMinKm(parseFloat((60 / speed).toFixed(2)));
    }
  };

  const handlePaceChange = (val) => {
    const pace = parseFloat(val);
    setPaceMinKm(pace || '');
    if (pace > 0) {
      setSpeedKmH(parseFloat((60 / pace).toFixed(2)));
    }
  };


  // Auto-dismiss errors
  useEffect(() => {
    if (error) {
      const timer = setTimeout(() => setError(null), 5000);
      return () => clearTimeout(timer);
    }
  }, [error]);

  const handleMapClick = useCallback((latlng) => {
    if (mode === 'p2p') {
      if (!startPoint) {
        setStartPoint(latlng);
      } else if (!endPoint) {
        setEndPoint(latlng);
      }
    } else {
      setStartPoint(latlng);
      setEndPoint(null);
    }
    // Clear previous route when clicking new points
    setRoute(null);
    setRouteStats(null);
  }, [mode, startPoint, endPoint]);

  const clearAll = () => {
    setStartPoint(null);
    setEndPoint(null);
    setRoute(null);
    setRouteStats(null);
    setError(null);
    setGoogleMapsUrl(null);
  };

  const generateP2PRoute = async () => {
    if (!startPoint || !endPoint) {
      setError('Please set both start and end points on the map');
      return;
    }

    setLoading(true);
    setError(null);
    try {
      const url = `${API_BASE}/point-to-point?startLat=${startPoint.lat}&startLon=${startPoint.lng}&endLat=${endPoint.lat}&endLon=${endPoint.lng}`;
      const res = await fetch(url);
      const data = await res.json();

      if (data.coordinates && data.coordinates.length > 0) {
        setRoute(data.coordinates);
        setRouteStats({ distance: data.distanceKm });
        setGoogleMapsUrl(data.googleMapsUrl || null);
      } else {
        setError(data.message || 'No route found');
      }
    } catch (err) {
      setError('Failed to connect to the backend. Is the server running?');
    } finally {
      setLoading(false);
    }
  };

  const generateLoopRoute = async () => {
    if (!startPoint) {
      setError('Please set a start point on the map');
      return;
    }

    setLoading(true);
    setError(null);
    try {
      const res = await fetch(`${API_BASE}/loop`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          startLat: startPoint.lat,
          startLon: startPoint.lng,
          targetDistanceKm: targetDistance,
        }),
      });
      const data = await res.json();

      if (data.coordinates && data.coordinates.length > 0) {
        setRoute(data.coordinates);
        setRouteStats({ distance: data.distanceKm });
        setGoogleMapsUrl(data.googleMapsUrl || null);
      } else {
        setError(data.message || 'No loop route found. Try a different distance.');
      }
    } catch (err) {
      setError('Failed to connect to the backend. Is the server running?');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="app-container">
      {/* Sidebar */}
      <div className="sidebar">
        <div className="sidebar-inner">
          {/* Header */}
          <div className="sidebar-header">
            <div className="logo">
              <div>
                <h1 className="logo-title">RunRoute</h1>
                <p className="logo-subtitle">Istanbul Edition</p>
              </div>
            </div>
          </div>

          {/* Mode Selector */}
          <div className="mode-selector">
            <button
              className={`mode-btn ${mode === 'p2p' ? 'active' : ''}`}
              onClick={() => { setMode('p2p'); clearAll(); }}
            >
              Point to Point
            </button>
            <button
              className={`mode-btn ${mode === 'loop' ? 'active' : ''}`}
              onClick={() => { setMode('loop'); clearAll(); }}
            >
              Loop Route
            </button>
          </div>

          {/* Pace Settings */}
          <div className="form-section pace-settings">
            <label className="form-label">Pace Settings</label>
            <div className="pace-inputs">
              <div className="pace-input-group">
                <input
                  type="number"
                  className="form-input"
                  value={speedKmH}
                  onChange={(e) => handleSpeedChange(e.target.value)}
                  min="1"
                  max="40"
                  step="0.1"
                  placeholder="5.0"
                />
                <span className="hint-text">Speed (km/h)</span>
              </div>
              <div className="pace-input-group">
                <input
                  type="number"
                  className="form-input"
                  value={paceMinKm}
                  onChange={(e) => handlePaceChange(e.target.value)}
                  min="1.5"
                  max="60"
                  step="0.1"
                  placeholder="12.0"
                />
                <span className="hint-text">Pace (min/km)</span>
              </div>
            </div>
          </div>

          {/* Route Form */}
          <div className="route-form">
            {mode === 'p2p' ? (
              <>
                <div className="form-section">
                  <label className="form-label">
                    <span className="label-dot start"></span>
                    Start Point
                  </label>
                  {startPoint ? (
                    <div className="pin-info">
                      <span>{startPoint.lat.toFixed(5)}, {startPoint.lng.toFixed(5)}</span>
                    </div>
                  ) : (
                    <p className="hint-text">Click on the map to set start</p>
                  )}
                </div>

                <div className="form-section">
                  <label className="form-label">
                    <span className="label-dot end"></span>
                    End Point
                  </label>
                  {endPoint ? (
                    <div className="pin-info">
                      <span>{endPoint.lat.toFixed(5)}, {endPoint.lng.toFixed(5)}</span>
                    </div>
                  ) : (
                    <p className="hint-text">
                      {startPoint ? 'Click on the map to set end' : 'Set start point first'}
                    </p>
                  )}
                </div>

                <div className="action-buttons">
                  <button
                    className="btn-primary"
                    onClick={generateP2PRoute}
                    disabled={!startPoint || !endPoint || loading}
                  >
                    {loading ? (
                      <span className="btn-loading">
                        <span className="spinner"></span> Routing...
                      </span>
                    ) : 'Generate Route'}
                  </button>
                  <button className="btn-secondary" onClick={clearAll}>
                    Clear
                  </button>
                </div>
              </>
            ) : (
              <>
                <div className="form-section">
                  <label className="form-label">
                    <span className="label-dot start"></span>
                    Start Point
                  </label>
                  {startPoint ? (
                    <div className="pin-info">
                      <span>{startPoint.lat.toFixed(5)}, {startPoint.lng.toFixed(5)}</span>
                    </div>
                  ) : (
                    <p className="hint-text">Click on the map to set start</p>
                  )}
                </div>

                <div className="form-section">
                  <label className="form-label">Target Distance</label>
                  <div className="distance-display">
                    <span className="distance-value">{targetDistance}</span>
                    <span className="distance-unit">km</span>
                  </div>
                  <input
                    type="range"
                    className="distance-slider"
                    min="1"
                    max="30"
                    step="0.5"
                    value={targetDistance}
                    onChange={(e) => setTargetDistance(parseFloat(e.target.value))}
                  />
                  <div className="slider-labels">
                    <span>1 km</span>
                    <span>30 km</span>
                  </div>
                </div>

                <div className="action-buttons">
                  <button
                    className="btn-primary"
                    onClick={generateLoopRoute}
                    disabled={!startPoint || loading}
                  >
                    {loading ? (
                      <span className="btn-loading">
                        <span className="spinner"></span> Generating...
                      </span>
                    ) : 'Generate Loop'}
                  </button>
                  <button
                    className="btn-secondary"
                    onClick={generateLoopRoute}
                    disabled={!startPoint || loading}
                  >
                    Randomize
                  </button>
                  <button className="btn-secondary" onClick={clearAll}>
                    Clear
                  </button>
                </div>
              </>
            )}
          </div>

          {/* Route Stats */}
          {routeStats && (
            <div className="route-stats fade-in">
              <h3 className="stats-title">Route Stats</h3>
              <div className="stats-grid">
                <div className="stat-card">
                  <div className="stat-info">
                    <span className="stat-value">{routeStats.distance.toFixed(2)}</span>
                    <span className="stat-label">km</span>
                  </div>
                </div>
                <div className="stat-card">
                  <div className="stat-info">
                    <span className="stat-value">{Math.round((routeStats.distance / (speedKmH || 5)) * 60)}</span>
                    <span className="stat-label">min</span>
                  </div>
                </div>
                <div className="stat-card">
                  <div className="stat-info">
                    <span className="stat-value">{paceMinKm || 12}</span>
                    <span className="stat-label">min/km</span>
                  </div>
                </div>
              </div>

              {googleMapsUrl && (
                <a
                  id="navigate-google-maps-btn"
                  className="btn-navigate"
                  href={googleMapsUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor">
                    <path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5s1.12-2.5 2.5-2.5 2.5 1.12 2.5 2.5-1.12 2.5-2.5 2.5z"/>
                  </svg>
                  Navigate in Google Maps
                </a>
              )}
            </div>
          )}

          {/* Footer */}
          <div className="sidebar-footer">
            <p>Powered by GraphHopper & OpenStreetMap</p>
          </div>
        </div>
      </div>

      {/* Map */}
      <div className="map-container">
        <MapContainer
          center={[41.0082, 28.9784]}
          zoom={13}
          style={{ width: '100%', height: '100%' }}
          zoomControl={false}
        >
          <TileLayer
            attribution='&copy; <a href="https://carto.com/">CARTO</a>'
            url="https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png"
          />
          <MapClickHandler onClick={handleMapClick} />

          {startPoint && <Marker position={startPoint} icon={startIcon} />}
          {endPoint && <Marker position={endPoint} icon={endIcon} />}

          {route && (
            <Polyline
              positions={route}
              pathOptions={{
                color: '#10b981',
                weight: 5,
                opacity: 0.85,
                lineCap: 'round',
                lineJoin: 'round',
              }}
            />
          )}
        </MapContainer>
      </div>

      {/* Loading Overlay */}
      {loading && (
        <div className="loading-overlay">
          <div className="loading-card">
            <div className="loading-spinner"></div>
            <p>Calculating route...</p>
          </div>
        </div>
      )}

      {/* Error Toast */}
      {error && (
        <div className="error-toast slide-up">
          <span>{error}</span>
          <button className="toast-close" onClick={() => setError(null)}>Clear</button>
        </div>
      )}
    </div>
  );
}

export default App;
