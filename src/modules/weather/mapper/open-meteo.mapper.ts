import { Injectable } from '@nestjs/common';
import { OpenMeteoForecastResponse } from '../../../integrations/weather/interfaces/weather.interface';
import { WeatherSnapshot } from '../interface/weather-snapshot.interface';

@Injectable()
export class OpenMeteoMapper {
  toSnapshot(data: OpenMeteoForecastResponse): WeatherSnapshot {
    const maxTemps = data.daily.temperature_2m_max;
    const minTemps = data.daily.temperature_2m_min;
    const rainfall = data.daily.rain_sum;
    const dailyAverageTemps = maxTemps.map(
      (max, index) => (max + minTemps[index]) / 2,
    );
    return {
      latitude: data.latitude,
      longitude: data.longitude,

      // Temperature
      averageTemperature: this.average(dailyAverageTemps),

      maxTemperature: Math.max(...maxTemps),

      minTemperature: Math.min(...minTemps),

      // Forecast rainfall
      totalRainfall30Days: null,

      rainfallLast24Hours: rainfall[0] ?? 0,

      rainfallForecast7Days: this.sum(rainfall),

      // Will be populated by CHIRPS/GDO service
      rainfallAnomaly: 0,
      droughtRisk: 0,
      capturedAt: new Date(),
    };
  }

  private average(values: number[]): number {
    return values.reduce((sum, value) => sum + value, 0) / values.length;
  }

  private sum(values: number[]): number {
    return values.reduce((sum, value) => sum + value, 0);
  }
}
