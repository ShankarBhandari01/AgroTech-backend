import { randomUUID } from 'crypto';
import { RequestContextService } from '../request-context/request-context.service';

export interface InitRequestContextOptions {
  req: any;
  context: RequestContextService;
  done: () => void;
}
// must init in the main.ts to store data in context
export function initRequestContext({
  req,
  context,
  done,
}: InitRequestContextOptions) {
  context.run(
    {
      requestId: randomUUID(),
      tenantId:
        typeof req.headers['x-tenant-id'] === 'string'
          ? req.headers['x-tenant-id']
          : undefined,
    },
    done,
  );
}
