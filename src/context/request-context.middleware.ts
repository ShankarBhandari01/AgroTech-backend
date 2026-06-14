import { Injectable, NestMiddleware } from '@nestjs/common';
import { Request, Response, NextFunction } from 'express';
import { RequestContextService } from './request-context.service';
import { randomUUID } from 'crypto';
import { AuthUser } from '../modules/auth/types/auth-user.type';

@Injectable()
export class RequestContextMiddleware implements NestMiddleware {
  constructor(private readonly context: RequestContextService) {}

  use(req: Request, res: Response, next: NextFunction) {
    const requestId = randomUUID();

    this.context.run(
      {
        requestId,
        user: req.user as AuthUser,
        tenantId: req.headers['x-tenant-id'] as string,
      },
      () => next(),
    );
  }
}
