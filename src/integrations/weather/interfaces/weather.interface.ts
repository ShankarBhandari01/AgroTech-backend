export interface OpenMeteoForecastResponse {
  latitude: number;
  longitude: number;

  daily: {
    time: string[];

    temperature_2m_max: number[];
    temperature_2m_min: number[];

    precipitation_sum: number[];

    rain_sum: number[];
  };
}

export interface WeatherSnapshot {
  latitude: number;
  longitude: number;

  temperatureMax: number;
  temperatureMin: number;

  rainfall24h: number;
  rainfall7d: number;

  capturedAt: Date;
}
