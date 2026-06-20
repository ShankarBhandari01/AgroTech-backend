import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';

import { Reflector } from '@nestjs/core';
import { Observable, lastValueFrom, from } from 'rxjs';

import { TRACE_KEY } from '../decorators/trace.decorator';
import { TelemetryService } from '../../infrastructure/observability/telemetry.service';

@Injectable()
export class TraceInterceptor implements NestInterceptor {
  constructor(
    private readonly telemetry: TelemetryService,
    private readonly reflector: Reflector,
  ) {}

  intercept(context: ExecutionContext, next: CallHandler): Observable<any> {
    const traceName =
      this.reflector.get<string>(TRACE_KEY, context.getHandler()) ??
      `${context.getClass().name}.${context.getHandler().name}`;

    return from(
      this.telemetry.trace(traceName, async () => {
        return lastValueFrom(next.handle());
      }),
    );
  }
}
