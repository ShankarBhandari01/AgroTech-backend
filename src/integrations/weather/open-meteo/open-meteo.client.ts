import { Injectable, BadGatewayException } from '@nestjs/common';
import { HttpService } from '@nestjs/axios';
import { firstValueFrom } from 'rxjs';

import {
  OpenMeteoForecastResponse,
  WeatherSnapshot,
} from '../interfaces/weather.interface';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { HttpClientService } from '../../../infrastructure/http/http-client.service';

@Injectable()
export class OpenMeteoClient {
  private readonly baseUrl = 'https://api.open-meteo.com/v1/forecast';

  constructor(
    private readonly httpClient: HttpClientService,
    private readonly logger: LoggerService,
  ) {}

  private async getForecast(
    latitude: number,
    longitude: number,
  ): Promise<OpenMeteoForecastResponse> {
    try {
      const data = await this.httpClient.get<OpenMeteoForecastResponse>(
        this.baseUrl,
        {
          params: {
            latitude,
            longitude,
            daily: [
              'temperature_2m_max',
              'temperature_2m_min',
              'precipitation_sum',
              'rain_sum',
            ].join(','),
            timezone: 'auto',
            forecast_days: 7,
          },
        },
      );

      return data;
    } catch (error) {
      this.logger.error('Open Meteo API failed', error);
      throw new BadGatewayException('Unable to fetch weather forecast');
    }
  }

  async getSnapshot(
    latitude: number,
    longitude: number,
  ): Promise<WeatherSnapshot> {
    const forecast = await this.getForecast(latitude, longitude);

    const daily = forecast.daily;

    const rainfall = daily.rain_sum ?? daily.precipitation_sum;

    const rainfall7d = rainfall.reduce((total, value) => total + value, 0);

    return {
      latitude,

      longitude,

      temperatureMax: daily.temperature_2m_max[0],

      temperatureMin: daily.temperature_2m_min[0],

      rainfall24h: rainfall[0] ?? 0,

      rainfall7d,

      capturedAt: new Date(),
    };
  }
}
