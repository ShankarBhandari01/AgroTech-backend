import {
  BadGatewayException,
  GatewayTimeoutException,
  Injectable,
} from '@nestjs/common';

import { ConfigService } from '@nestjs/config';

import { LoggerService } from '../../infrastructure/logger/logger.service';
import { TelemetryService } from '../../infrastructure/observability/telemetry.service';
import { HttpClientService } from '../../infrastructure/http/http-client.service';

import {
  PredictionResponse,
  PredictPayload,
} from '../../modules/machine-learning/interfaces/prediction.interface';

@Injectable()
export class MLService {
  private baseUrl: string;
  private authorization: string;

  constructor(
    private readonly httpClient: HttpClientService,
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
    private readonly telemetry: TelemetryService,
  ) {
    const secretKey = this.configService.get<string>('ai.serviceKey');

    this.baseUrl = this.configService.getOrThrow<string>('ai.serviceUrl');

    this.authorization = `Bearer ${secretKey}`;
  }

  async predict(data: PredictPayload): Promise<PredictionResponse> {
    const start = Date.now();

    return this.telemetry.trace(
      'ai-service-predict',

      async () => {
        try {
          return await this.httpClient.post<PredictionResponse>(
            `${this.baseUrl}/predict`,
            data,
            {
              headers: {
                Authorization: this.authorization,
              },
            },
          );
        } catch (error: any) {
          this.logger.error(`AI prediction failed: ${error.message}`);

          if (error.code === 'ECONNABORTED' || error.name === 'TimeoutError') {
            throw new GatewayTimeoutException('AI service timeout');
          }

          throw new BadGatewayException({
            message:
              error.response?.data ?? error.message ?? 'AI service unavailable',

            service: 'fastapi-ml',
          });
        }
      },

      {
        service: 'fastapi-ml',
        endpoint: '/predict',
        model: 'agri-risk-v1',
        durationMs: Date.now() - start,
      },
    );
  }

  async healthCheck() {
    return this.httpClient.get(`${this.baseUrl}/health`, {
      headers: {
        Authorization: this.authorization,
      },
    });
  }
}
