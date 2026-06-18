import {
  CallHandler,
  ExecutionContext,
  Injectable,
  NestInterceptor,
} from '@nestjs/common';
import { randomUUID } from 'crypto';

import { RequestContextService } from '../../infrastructure/context/request-context.service';
@Injectable()
export class RequestContextInterceptor implements NestInterceptor {
  constructor(private readonly context: RequestContextService) {
    console.log('RequestContextInterceptor initialized');
  }

  intercept(ctx: ExecutionContext, next: CallHandler) {
    const req = ctx.switchToHttp().getRequest();

    return this.context.run(
      {
        requestId: randomUUID(),
        tenantId: req.headers['x-tenant-id'],
      },
      () => next.handle(),
    );
  }
}
