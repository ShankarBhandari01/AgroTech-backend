import { Injectable, Scope } from '@nestjs/common';
import { AsyncLocalStorage } from 'node:async_hooks';

export interface RequestContextData {
  requestId: string;
  tenantId: string | '';
  tenantSlug: string | '';
  userId?: string;
  sessionId?: string;
  roleName?: string[];
  permissions?: string[];
}

@Injectable()
export class RequestContextService {
  constructor() {}
  private readonly als = new AsyncLocalStorage<RequestContextData>();

  run<T>(data: RequestContextData, cb: () => T): T {
    return this.als.run(data, cb);
  }

  getStore(): RequestContextData {
    const store = this.als.getStore() ?? {
      requestId: '',
      tenantId: '',
      tenantSlug: '',
    };
    return store;
  }
}
