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

export interface NasaWeatherResponse {
  type: 'Feature';
  geometry: {
    type: 'Point';
    coordinates: [number, number, number];
  };
  properties: {
    parameter: {
      PRECTOTCORR: Record<string, number>;
      T2M: Record<string, number>;
    };
  };
  header: {
    start: string;
    end: string;
  };
}
