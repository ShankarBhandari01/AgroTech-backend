/* import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';

import { Observable, tap } from 'rxjs';
import { PinoLogger } from 'nestjs-pino';

@Injectable()
export class LoggingInterceptor implements NestInterceptor {
  constructor(private readonly logger: PinoLogger) {}

  intercept(contextCtx: ExecutionContext, next: CallHandler): Observable<any> {
    const start = Date.now();
    const req = contextCtx.switchToHttp().getRequest();

    return next.handle().pipe(
      tap({
        next: () => this.log(req, start),
        error: () => this.log(req, start),
      }),
    );
  }

  private log(req: any, start: number) {
    const responseTime = Date.now() - start;

    this.logger.info(
      {
        method: req.method,
        url: req.url,
        responseTime,
      },
      'HTTP Request completed',
    );
  }
}
 */