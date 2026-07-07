import { Injectable } from '@nestjs/common';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { TelemetryService } from '../../../infrastructure/observability/telemetry.service';
import { NasaWeatherClient } from '../../../integrations/weather/nasa/nasa-powerClient';
import { OpenMeteoClient } from '../../../integrations/weather/open-meteo/open-meteo.client';
import { OpenMeteoMapper } from '../mapper/open-meteo.mapper';
import { NasaWeatherMapper } from '../mapper/nasa-weather.mapper';
import { ChirpsClient } from '../../../integrations/weather/chirps/chirps.client';
@Injectable()
export class WeatherService {
  constructor(
    private readonly openMeteoClient: OpenMeteoClient,
    private readonly nasaWeatherClient: NasaWeatherClient,
    private readonly logger: LoggerService,
    private readonly telemetry: TelemetryService,
    private readonly openMeteoMapper: OpenMeteoMapper,
    private readonly nasaWeatherMapper: NasaWeatherMapper,
    private readonly chirps: ChirpsClient,
  ) {}

  async getNasaWeatherData(latitude: number, longitude: number): Promise<any> {
    try {
      return this.telemetry.trace(
        'weather-service-get-weather-data',
        async () => {
          const weatherData = await this.nasaWeatherClient.getSnapshot(
            latitude,
            longitude,
          );
          const snapshot = this.nasaWeatherMapper.toSnapshot(weatherData);
          return snapshot;
        },
      );
    } catch (error) {
      this.logger.error(
        `Failed to fetch weather data for lat: ${latitude}, lon: ${longitude}`,
        error,
      );
      throw error;
    }
  }

  async getOpenMeteoWeatherData(
    latitude: number,
    longitude: number,
  ): Promise<any> {
    try {
      return this.telemetry.trace(
        'weather-service-get-open-meteo-weather-data',
        async () => {
          const weatherData = await this.openMeteoClient.getSnapshot(
            latitude,
            longitude,
          );
          const snapshot = this.openMeteoMapper.toSnapshot(weatherData);
          return snapshot;
        },
      );
    } catch (error) {
      this.logger.error(
        `Failed to fetch Open Meteo weather data for lat: ${latitude}, lon: ${longitude}`,
        error,
      );
      throw error;
    }
  }
  async getRainFall(latitude: number, longitude: number): Promise<any> {
    try {
      return this.telemetry.trace(
        'weather-service-get-chirps-rainfall-data',
        async () => {
          const rainfall = await this.chirps.getRainfall(latitude, longitude);
          return rainfall;
        },
      );
    } catch (error) {
      this.logger.error(
        `Failed to fetch Open Meteo weather data for lat: ${latitude}, lon: ${longitude}`,
        error,
      );
      throw error;
    }
  }
}
