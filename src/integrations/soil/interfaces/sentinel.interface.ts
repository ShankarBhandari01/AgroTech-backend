export interface SentinelNdviResponse {
  latitude: number;

  longitude: number;

  ndvi: number | null;

  cloudCoverage: number | null;

  capturedAt: Date;
}
