/**
 * Mock data for demonstration
 * In production, this would be fetched from the database
 */

export const regions = [
  {
    id: '11111111-1111-1111-1111-111111111111',
    name: 'Kano State',
    district: 'Kano Municipal',
    coordinates: { lat: 12.0022, lng: 8.5920 },
    area_hectares: 15000,
    farmers_count: 450,
  },
  {
    id: '22222222-2222-2222-2222-222222222222',
    name: 'Kaduna State',
    district: 'Kaduna North',
    coordinates: { lat: 10.5222, lng: 7.4383 },
    area_hectares: 18000,
    farmers_count: 520,
  },
  {
    id: '33333333-3333-3333-3333-333333333333',
    name: 'Niger State',
    district: 'Chanchaga',
    coordinates: { lat: 9.9322, lng: 5.5975 },
    area_hectares: 12000,
    farmers_count: 380,
  },
];

export const alerts = [
  {
    id: '1',
    region_id: '11111111-1111-1111-1111-111111111111',
    region_name: 'Kano State',
    title: 'High Temperature Alert',
    description: 'Temperature exceeding safe limits for wheat cultivation',
    level: 'high' as const,
    type: 'irrigation' as const,
    status: 'active' as const,
    crop: 'wheat' as const,
    issued_at: new Date().toISOString(),
    expires_at: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
    risk_score: 75,
    affected_farmers: 12,
    affected_hectares: 450,
  },
  {
    id: '2',
    region_id: '22222222-2222-2222-2222-222222222222',
    region_name: 'Kaduna State',
    title: 'Low Soil Moisture',
    description: 'Critical soil moisture levels detected',
    level: 'critical' as const,
    type: 'irrigation' as const,
    status: 'active' as const,
    crop: 'maize' as const,
    issued_at: new Date().toISOString(),
    expires_at: new Date(Date.now() + 3 * 24 * 60 * 60 * 1000).toISOString(),
    risk_score: 85,
    affected_farmers: 25,
    affected_hectares: 800,
  },
  {
    id: '3',
    region_id: '33333333-3333-3333-3333-333333333333',
    region_name: 'Niger State',
    title: 'Pest Infestation Risk',
    description: 'Armyworm population detected in crop fields',
    level: 'medium' as const,
    type: 'pest_control' as const,
    status: 'active' as const,
    crop: 'maize' as const,
    issued_at: new Date().toISOString(),
    expires_at: new Date(Date.now() + 5 * 24 * 60 * 60 * 1000).toISOString(),
    risk_score: 60,
    affected_farmers: 18,
    affected_hectares: 550,
  },
];

export const weatherData = [
  {
    region_id: '11111111-1111-1111-1111-111111111111',
    region_name: 'Kano State',
    date: new Date().toISOString(),
    temperature_max: 32,
    temperature_min: 18,
    rainfall_mm: 2.5,
    humidity_pct: 65,
    wind_speed_kmh: 12,
    drought_index: 0.4,
    flood_risk: 0.1,
  },
  {
    region_id: '22222222-2222-2222-2222-222222222222',
    region_name: 'Kaduna State',
    date: new Date().toISOString(),
    temperature_max: 30,
    temperature_min: 20,
    rainfall_mm: 0.5,
    humidity_pct: 45,
    wind_speed_kmh: 15,
    drought_index: 0.7,
    flood_risk: 0.05,
  },
  {
    region_id: '33333333-3333-3333-3333-333333333333',
    region_name: 'Niger State',
    date: new Date().toISOString(),
    temperature_max: 28,
    temperature_min: 16,
    rainfall_mm: 5.2,
    humidity_pct: 72,
    wind_speed_kmh: 10,
    drought_index: 0.2,
    flood_risk: 0.3,
  },
];

export const cropHealth = [
  {
    region_id: '11111111-1111-1111-1111-111111111111',
    crop: 'wheat' as const,
    ndvi_score: 0.85,
    pest_pressure: 15,
    disease_incidence: 5,
    yield_forecast_pct: 92,
    stage: 'grain_fill' as const,
  },
  {
    region_id: '22222222-2222-2222-2222-222222222222',
    crop: 'maize' as const,
    ndvi_score: 0.72,
    pest_pressure: 35,
    disease_incidence: 12,
    yield_forecast_pct: 78,
    stage: 'flowering' as const,
  },
  {
    region_id: '33333333-3333-3333-3333-333333333333',
    crop: 'rice' as const,
    ndvi_score: 0.88,
    pest_pressure: 8,
    disease_incidence: 3,
    yield_forecast_pct: 95,
    stage: 'grain_fill' as const,
  },
];

export const interventions = [
  {
    id: '1',
    alert_id: '1',
    worker_id: 'w1',
    worker_name: 'John Doe',
    region_name: 'Kano State',
    type: 'irrigation' as const,
    status: 'in_progress' as const,
    scheduled_date: new Date().toISOString(),
    notes: 'Irrigation system setup in progress',
  },
  {
    id: '2',
    alert_id: '2',
    worker_id: 'w2',
    worker_name: 'Jane Smith',
    region_name: 'Kaduna State',
    type: 'pest_control' as const,
    status: 'completed' as const,
    scheduled_date: new Date(
      Date.now() - 2 * 24 * 60 * 60 * 1000,
    ).toISOString(),
    notes: 'Pest control measures applied successfully',
    outcome: 'Pest population reduced by 70%',
  },
];

export const alertTrendData = [
  {
    date: '2026-01-01',
    critical: 2,
    high: 3,
    medium: 4,
    low: 5,
  },
  {
    date: '2026-01-02',
    critical: 1,
    high: 4,
    medium: 3,
    low: 6,
  },
  {
    date: '2026-01-03',
    critical: 3,
    high: 2,
    medium: 5,
    low: 4,
  },
  {
    date: '2026-01-04',
    critical: 2,
    high: 5,
    medium: 4,
    low: 3,
  },
  {
    date: '2026-01-05',
    critical: 4,
    high: 3,
    medium: 2,
    low: 5,
  },
  {
    date: '2026-01-06',
    critical: 1,
    high: 2,
    medium: 6,
    low: 4,
  },
  {
    date: '2026-01-07',
    critical: 3,
    high: 4,
    medium: 3,
    low: 2,
  },
];

export const extensionWorkers = [
  {
    id: '1',
    name: 'John Doe',
    region_id: '11111111-1111-1111-1111-111111111111',
    phone: '+1234567890',
    email: 'john@example.com',
    active_cases: 5,
    specialty: ['irrigation', 'pest_control'] as const,
  },
];

export const dashboardStats = {
  total_alerts: 42,
  critical_alerts: 8,
  active_interventions: 12,
  farmers_at_risk: 125,
  hectares_at_risk: 3500,
  alerts_resolved_this_week: 6,
  avg_response_time_hours: 4.5,
};

export const interventionTypeData = [
  { name: 'Pest Control', value: 12, color: '#ef4444' },
  { name: 'Irrigation', value: 8, color: '#3b82f6' },
  { name: 'Fertilizer', value: 15, color: '#10b981' },
  { name: 'Disease Management', value: 10, color: '#f59e0b' },
];
