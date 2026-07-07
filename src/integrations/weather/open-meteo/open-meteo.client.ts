import { Injectable, BadGatewayException } from '@nestjs/common';

import {
  OpenMeteoForecastResponse,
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
  ): Promise<OpenMeteoForecastResponse> {
    const forecast = await this.getForecast(latitude, longitude);
    return forecast;
  }
}
