import { Injectable } from '@nestjs/common';

import { trace, SpanStatusCode, Tracer } from '@opentelemetry/api';
import { LoggerService } from '../logger/logger.service';
import { ConfigService } from '@nestjs/config';

@Injectable()
export class TelemetryService {
  private readonly tracer: Tracer;
  constructor(
    private readonly logger: LoggerService,
    private readonly configService: ConfigService,
  ) {
    const opentelemetryServiceName = this.configService.getOrThrow<string>(
      'opentelemetry.serviceName',
    );

    this.tracer = trace.getTracer(opentelemetryServiceName);
  }

  async startSpan<T>(
    name: string,
    fn: () => Promise<T>,
    attributes?: Record<string, string | number>,
  ): Promise<T> {
    const span = this.tracer.startSpan(name);

    if (attributes) {
      span.setAttributes(attributes);
    }

    try {
      const result = await fn();

      span.setStatus({
        code: SpanStatusCode.OK,
      });

      return result;
    } catch (error) {
      span.recordException(error as Error);

      span.setStatus({
        code: SpanStatusCode.ERROR,
      });

      throw error;
    } finally {
      span.end();
    }
  }
}
