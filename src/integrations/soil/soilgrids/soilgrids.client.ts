import { Injectable, BadGatewayException } from '@nestjs/common';


import { ConfigService } from '@nestjs/config';

import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { SoilSnapshot } from '../interfaces/soil.interface';
import { HttpClientService } from '../../../infrastructure/http/http-client.service';

@Injectable()
export class SoilClient {
  private readonly baseUrl: string;

  constructor(
    private readonly http: HttpClientService,

    private readonly config: ConfigService,

    private readonly logger: LoggerService,
  ) {
    this.baseUrl =
      this.config.get<string>('soil.url') ??
      'https://rest.isric.org/soilgrids/v2.0';
  }

  async getSoilData(
    latitude: number,

    longitude: number,
  ): Promise<SoilSnapshot> {
    try {
      const data = await this.http.get(`${this.baseUrl}/properties/query`, {
        params: {
          lon: longitude,

          lat: latitude,

          property: ['phh2o', 'nitrogen', 'soc', 'clay', 'sand', 'silt'],

          depth: ['0-5cm'],

          value: ['mean'],
        },
      });

      return {
        latitude,

        longitude,

        ph: this.extractValue(data, 'phh2o'),

        nitrogen: this.extractValue(data, 'nitrogen'),

        organicCarbon: this.extractValue(data, 'soc'),

        clay: this.extractValue(data, 'clay'),

        sand: this.extractValue(data, 'sand'),

        silt: this.extractValue(data, 'silt'),

        capturedAt: new Date(),
      };
    } catch (error) {
      this.logger.error('SoilGrids request failed', error);

      throw new BadGatewayException('Unable to fetch soil information');
    }
  }

  private extractValue(
    data: any,

    property: string,
  ): number | null {
    try {
      const layer = data.properties.layers.find(
        (x: any) => x.name === property,
      );

      return layer?.depths?.[0]?.values?.mean ?? null;
    } catch {
      return null;
    }
  }
}
