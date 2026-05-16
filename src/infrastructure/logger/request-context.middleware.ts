import { Injectable, NestMiddleware } from '@nestjs/common';
import { randomUUID } from 'crypto';

@Injectable()
export class RequestContextMiddleware implements NestMiddleware {
  use(req: any, res: any, next: () => void) {
    req.requestId = randomUUID();

    res.setHeader('x-request-id', req.requestId);

    next();
  }
}
