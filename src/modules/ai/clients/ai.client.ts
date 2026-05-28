import {
  BadGatewayException,
  GatewayTimeoutException,
  Injectable,
} from '@nestjs/common';
import { HttpService } from '@nestjs/axios';
import { firstValueFrom } from 'rxjs';
import {
  PredictionResponse,
  PredictPayload,
} from '../interfaces/prediction.interface';
import { ConfigService } from '@nestjs/config';
import { AxiosError } from 'axios';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { TelemetryService } from '../../../infrastructure/observability/telemetry.service';

@Injectable()
export class AiClient {
  private readonly baseUrl: string;
  private readonly bearerToken: string;
  constructor(
    private readonly http: HttpService,
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
    private readonly telemetry: TelemetryService,
  ) {
    const secretKey = this.configService.get<string>('ai.serviceKey');
    this.baseUrl = this.configService.getOrThrow<string>('ai.serviceUrl');
    this.bearerToken = `Bearer ${secretKey}`;

    // Set default headers for all requests
    this.http.axiosRef.defaults.baseURL = this.baseUrl;
    this.http.axiosRef.defaults.headers.common.Authorization = this.bearerToken;
  }

  private async predict(data: PredictPayload): Promise<PredictionResponse> {
    try {
      const { data: responseData } = await firstValueFrom(
        this.http.post('/predict', data),
      );

      return responseData;
    } catch (error) {
      const err = error as AxiosError;
      this.logger.error(`AI service request failed: ${err.message}`);

      if (err.code === 'ECONNABORTED') {
        throw new GatewayTimeoutException('AI service timeout');
      }
      if (err.response) {
        throw new BadGatewayException({
          message: err.response.data || 'AI service error',
          upstreamStatus: err.response.status,
        });
      }

      throw new BadGatewayException('Unable to connect to AI service');
    }
  }
  async watchPrediction(data: PredictPayload): Promise<PredictionResponse> {
    const start = Date.now();
    return this.telemetry.startSpan(
      'ai-service-predict',

      async () => {
        return this.predict(data);
      },

      {
        service: 'fastapi-ml',
        endpoint: '/predict',
        model: 'agri-risk-v1',
        durationMs: Date.now() - start,
      },
    );
  }
}
