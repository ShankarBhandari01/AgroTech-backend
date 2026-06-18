import { Injectable, NestMiddleware } from '@nestjs/common';
import { Request, Response, NextFunction } from 'express';
import { randomUUID } from 'crypto';
import { RequestContextService } from './request-context.service';

@Injectable()
export class RequestContextMiddleware implements NestMiddleware {
  constructor(private readonly context: RequestContextService) {}

  use(req: Request, res: Response, next: NextFunction) {
    const requestId = randomUUID();

    const tenantId = req.headers['x-tenant-id'];

    this.context.run(
      {
        requestId,
        tenantId: typeof tenantId === 'string' ? tenantId : undefined,
      },
      () => next(),
    );
  }
}
