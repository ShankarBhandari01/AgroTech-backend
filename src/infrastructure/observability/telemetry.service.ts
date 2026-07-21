import { Injectable, Scope } from '@nestjs/common';
import { SpanStatusCode, trace, Tracer } from '@opentelemetry/api';
import { ConfigService } from '@nestjs/config';
import { RequestContextService } from '../../common/request-context/request-context.service';

@Injectable({ scope: Scope.DEFAULT })
export class TelemetryService {
  private readonly tracer: Tracer;

  constructor(
    config: ConfigService,
    private readonly context: RequestContextService,
  ) {
    this.tracer = trace.getTracer(
      config.get<string>('opentelemetry.serviceName') || 'default-service',
    );
  }

  async trace<T>(
    name: string,
    fn: () => Promise<T>,
    attributes?: Record<string, string | number | boolean>,
  ): Promise<T> {
    return this.tracer.startActiveSpan(name, async (span) => {
      const store = this.context.getStore();

      if (store) {
        span.setAttributes({
          'request.id': store.requestId,
          'tenant.id': store.tenantId,
          'user.id': store.userId,
          'role.name': store.roleName,
        });
      }

      if (attributes) {
        span.setAttributes(attributes);
      }

      try {
        const result = await fn();

        span.setStatus({
          code: SpanStatusCode.OK,
        });

        return result;
      } catch (err) {
        span.recordException(err as Error);

        span.setStatus({
          code: SpanStatusCode.ERROR,
          message: (err as Error).message,
        });

        throw err;
      } finally {
        span.end();
      }
    });
  }
}
