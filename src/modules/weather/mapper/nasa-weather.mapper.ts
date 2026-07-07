import { NasaWeatherResponse } from '../../../integrations/weather/interfaces/weather.interface';
import { Injectable } from '@nestjs/common';
import { WeatherSnapshot } from '../interface/weather-snapshot.interface';

@Injectable()
export class NasaWeatherMapper {
  toSnapshot(data: NasaWeatherResponse): WeatherSnapshot {
    const rainfall = Object.values(data.properties.parameter.PRECTOTCORR);
    const temps = Object.values(data.properties.parameter.T2M);
    console.log('rainfall',rainfall)
    console.log('temps',temps)
    return {
      latitude: data.geometry.coordinates[1],
      longitude: data.geometry.coordinates[0],
      averageTemperature: temps.reduce((a, b) => a + b, 0) / temps.length,
      maxTemperature: Math.max(...temps),
      minTemperature: Math.min(...temps),
      totalRainfall30Days: rainfall.reduce((a, b) => a + b, 0),
      rainfallLast24Hours: rainfall.at(-1) ?? 0,
      rainfallForecast7Days: 0,
      rainfallAnomaly: 0,
      droughtRisk: 0,

      capturedAt: new Date(),
    };
  }
}
