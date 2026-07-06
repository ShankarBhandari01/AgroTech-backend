import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { TelemetryService } from '../../../infrastructure/observability/telemetry.service';
import { HttpClientService } from '../../../infrastructure/http/http-client.service';

@Injectable()
export class NasaWeatherClient {
  private baseUrl: string;
  constructor(
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
    private readonly telemetry: TelemetryService,
    private readonly http: HttpClientService,
  ) {
    this.baseUrl = this.configService.getOrThrow<string>('weather.nasaApiUrl');
  }

  getSnapshot(lat: number, lon: number) {
    return this.http.get(this.baseUrl, {
      params: {
        latitude: lat,
        longitude: lon,
        parameters: 'PRECTOTCORR,T2M',
        community: 'AG',
        format: 'JSON',
      },
    });
  }
}
