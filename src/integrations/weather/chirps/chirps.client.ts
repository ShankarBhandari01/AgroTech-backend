import { Injectable } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';

import { HttpClientService } from '../../../infrastructure/http/http-client.service';

@Injectable()
export class ChirpsClient {
  private readonly baseUrl: string;

  constructor(
    private readonly http: HttpClientService,
    private readonly config: ConfigService,
  ) {
    this.baseUrl = this.config.getOrThrow('weather.chirpsUrl');
  }

  async getRainfall(latitude: number, longitude: number) {
    return this.http.get(this.baseUrl, {
      params: {
        lat: latitude,
        lon: longitude,
      },
    });
  }
}
