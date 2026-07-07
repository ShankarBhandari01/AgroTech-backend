export interface WeatherSnapshot {
  latitude: number;
  longitude: number;

  // Temperature
  averageTemperature: number;
  maxTemperature: number;
  minTemperature: number;

  // Rainfall
  totalRainfall30Days?: number | null;
  rainfallLast24Hours: number;
  rainfallForecast7Days: number;

  // Derived weather features
  rainfallAnomaly: number | 0;

  // Drought
  droughtRisk: number | 0;

  // Drought indices (GDO)
  spi?: number; // Standardized Precipitation Index
  spei?: number; // Standardized Precipitation Evapotranspiration Index
  cdi?: number; // Combined Drought Indicator

  // Optional future features
  soilMoisture?: number;
  ndvi?: number;

  capturedAt: Date;
}
