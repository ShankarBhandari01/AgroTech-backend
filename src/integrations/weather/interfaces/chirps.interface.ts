export interface ChirpsRainfall {
  latitude: number;
  longitude: number;
  
  rainfall24h: number;
  rainfall7d: number;
  rainfall30d: number;

  rainfallAnomaly: number;

  capturedAt: Date;
}
