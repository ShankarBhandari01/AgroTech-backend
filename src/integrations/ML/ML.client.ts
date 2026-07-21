import {
  GatewayTimeoutException,
  HttpException,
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
import { CircuitBreaker, CircuitBreakerException } from '../../common/utils/circuit-breaker';

@Injectable()
export class MLService {
  private baseUrl: string;
  private authorization: string;
  private readonly circuitBreaker: CircuitBreaker;

  constructor(
    private readonly httpClient: HttpClientService,
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
    private readonly telemetry: TelemetryService,
  ) {
    const secretKey = this.configService.get<string>('ai.serviceKey');
    this.baseUrl = this.configService.getOrThrow<string>('ai.serviceUrl');
    this.authorization = `Bearer ${secretKey}`;
    
    this.circuitBreaker = new CircuitBreaker('MLService', {
      failureThreshold: 3, // trip breaker after 3 failures
      cooldownPeriod: 30000, // cooldown for 30s before half-open state
      successThreshold: 2, // 2 successes to close breaker again
      onStateChange: (name, from, to) => {
        this.logger.warn(`Circuit Breaker [${name}] state changed from ${from} to ${to}`);
      },
    });
  }

  getCircuitBreakerState(): 'CLOSED' | 'OPEN' | 'HALF_OPEN' {
    return this.circuitBreaker.getState();
  }

  async predict(data: PredictPayload): Promise<PredictionResponse> {
    const start = Date.now();

    try {
      return await this.circuitBreaker.execute(async () => {
        return this.telemetry.trace(
          'ai-service-predict',

          async () => {
            try {
              const pythonPayload = {
                farmer_id: data.farmerId,
                model_name: data.modelName || 'farmerXential_model',
                model_alias: data.modelAlias || 'prod',
              };
              return await this.httpClient.post<PredictionResponse>(
                `${this.baseUrl}/predict/farmer`,
                pythonPayload,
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

              const statusCode = error.response?.status || 502;
              const errorMessage = error.response?.data?.detail || error.response?.data?.message || error.message || 'AI service unavailable';

              throw new HttpException(
                {
                  message: errorMessage,
                  service: 'fastapi-ml',
                },
                statusCode,
              );
            }
          },

          {
            service: 'fastapi-ml',
            endpoint: '/predict',
            model: 'agri-risk-v1',
            durationMs: Date.now() - start,
          },
        );
      });
    } catch (error: any) {
      if (error instanceof CircuitBreakerException) {
        throw new HttpException(
          {
            message: 'ML Service temporarily unavailable (Circuit Breaker active)',
            service: 'fastapi-ml',
            code: 'CIRCUIT_BREAKER_OPEN',
          },
          503, // Service Unavailable
        );
      }
      throw error;
    }
  }

  async healthCheck() {
    return this.httpClient.get(`${this.baseUrl}/health`, {
      headers: {
        Authorization: this.authorization,
      },
    });
  }

  async getCropHealth() {
    const start = Date.now();
    try {
      return await this.circuitBreaker.execute(async () => {
        return this.telemetry.trace(
          'ai-service-crop-health',
          async () => {
            try {
              return await this.httpClient.get(
                `${this.baseUrl}/predict/crop-health`,
                {
                  headers: {
                    Authorization: this.authorization,
                  },
                },
              );
            } catch (error: any) {
              this.logger.error(`Crop health fetch failed: ${error.message}`);
              const statusCode = error.response?.status || 502;
              const errorMessage = error.response?.data?.detail || error.response?.data?.message || error.message || 'AI service unavailable';

              throw new HttpException(
                {
                  message: errorMessage,
                  service: 'fastapi-ml',
                },
                statusCode,
              );
            }
          },
          {
            service: 'fastapi-ml',
            endpoint: '/predict/crop-health',
            durationMs: Date.now() - start,
          },
        );
      });
    } catch (error: any) {
      if (error instanceof CircuitBreakerException) {
        throw new HttpException(
          {
            message: 'ML Service temporarily unavailable (Circuit Breaker active)',
            service: 'fastapi-ml',
            code: 'CIRCUIT_BREAKER_OPEN',
          },
          503,
        );
      }
      throw error;
    }
  }
}
