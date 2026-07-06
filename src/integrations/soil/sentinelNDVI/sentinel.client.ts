import { Injectable, BadGatewayException } from '@nestjs/common';

import { ConfigService } from '@nestjs/config';

import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { SentinelNdviResponse } from '../interfaces/sentinel.interface';
import { HttpClientService } from '../../../infrastructure/http/http-client.service';

@Injectable()
export class SentinelClient {
  private accessToken?: string;

  private tokenExpiresAt?: number;

  constructor(
    private readonly http: HttpClientService,

    private readonly config: ConfigService,

    private readonly logger: LoggerService,
  ) {}

  private async getAccessToken(): Promise<string> {
    if (
      this.accessToken &&
      this.tokenExpiresAt &&
      Date.now() < this.tokenExpiresAt
    ) {
      return this.accessToken;
    }

    try {
      const body = new URLSearchParams();

      body.append('grant_type', 'client_credentials');

      body.append('client_id', this.config.getOrThrow('sentinel.clientId'));

      body.append(
        'client_secret',
        this.config.getOrThrow('sentinel.clientSecret'),
      );

      const data: any = this.http.post(
        this.config.getOrThrow('sentinel.tokenUrl'),

        body,

        {
          headers: {
            'Content-Type': 'application/x-www-form-urlencoded',
          },
        },
      );

      this.accessToken = data.access_token;

      this.tokenExpiresAt = Date.now() + (data.expires_in - 60) * 1000;

      return this.accessToken!;
    } catch (error) {
      this.logger.error('Sentinel authentication failed', error);

      throw new BadGatewayException('Sentinel authentication failed');
    }
  }

  async getNDVI(
    latitude: number,
    longitude: number,
  ): Promise<SentinelNdviResponse> {
    const token = await this.getAccessToken();

    const delta = 0.01;

    const bbox = [
      longitude - delta,

      latitude - delta,

      longitude + delta,

      latitude + delta,
    ];

    const request = {
      input: {
        bounds: {
          bbox,
        },

        data: [
          {
            type: 'sentinel-2-l2a',

            dataFilter: {
              maxCloudCoverage: 20,

              mosaickingOrder: 'leastCC',
            },
          },
        ],
      },

      output: {
        width: 1,

        height: 1,

        responses: [
          {
            identifier: 'default',

            format: {
              type: 'image/tiff',
            },
          },
        ],
      },

      evalscript: `

      //VERSION=3


      function setup(){

        return {

          input:[
            "B04",
            "B08"
          ],

          output:{
            bands:1,
            sampleType:
            "FLOAT32"
          }

        };

      }



      function evaluatePixel(sample){


        let ndvi =
          (
            sample.B08 -
            sample.B04
          )
          /
          (
            sample.B08 +
            sample.B04
          );


        return [
          ndvi
        ];

      }

      `,
    };

    try {
      const response: any = await this.http.post(
        this.config.getOrThrow('sentinel.processUrl'),

        request,

        {
          headers: {
            Authorization: `Bearer ${token}`,

            'Content-Type': 'application/json',
          },

          responseType: 'arraybuffer',
        },
      );

      const ndvi = this.parseNdvi(response.data);

      return {
        latitude,

        longitude,

        ndvi,

        cloudCoverage: null,

        capturedAt: new Date(),
      };
    } catch (error) {
      this.logger.error('Sentinel NDVI request failed', error);

      throw new BadGatewayException('Unable to fetch satellite data');
    }
  }

  private parseNdvi(buffer: Buffer): number | null {
    /**
     * Response is GeoTIFF.
     *
     * For production:
     *
     * npm install geotiff
     *
     * Read raster pixel values
     * and calculate average NDVI.
     *
     */

    return null;
  }
}
