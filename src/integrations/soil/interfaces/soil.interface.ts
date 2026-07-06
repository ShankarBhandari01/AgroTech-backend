export interface SoilSnapshot {
  latitude: number;

  longitude: number;

  ph: number | null;

  nitrogen: number | null;

  organicCarbon: number | null;

  clay: number | null;

  sand: number | null;

  silt: number | null;

  capturedAt: Date;
}
