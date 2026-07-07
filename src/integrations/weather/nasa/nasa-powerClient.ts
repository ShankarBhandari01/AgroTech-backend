import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { TelemetryService } from '../../../infrastructure/observability/telemetry.service';
import { HttpClientService } from '../../../infrastructure/http/http-client.service';
import { NasaWeatherResponse } from '../interfaces/weather.interface';

@Injectable()
export class NasaWeatherClient {
  private baseUrl: string;
  constructor(
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
    private readonly http: HttpClientService,
  ) {
    this.baseUrl = this.configService.getOrThrow<string>('weather.nasaApiUrl');
  }
  private formatDate(date: Date): string {
    return date.toISOString().slice(0, 10).replace(/-/g, '');
  }
  getSnapshot(lat: number, lon: number):Promise<NasaWeatherResponse> {
    try {
      const end = new Date();
      const start = new Date();
      start.setDate(end.getDate() - 30);

      return this.http.get(this.baseUrl, {
        params: {
          latitude: lat,
          longitude: lon,

          parameters: 'PRECTOTCORR,T2M',
          community: 'AG',

          start: this.formatDate(start),
          end: this.formatDate(end),

          format: 'JSON',
        },
      });
    } catch (error) {
      this.logger.error('NASA POWER API failed', error);
      throw new Error('Unable to fetch weather snapshot');
    }
  }
}
