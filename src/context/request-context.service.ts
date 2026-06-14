import { Injectable } from '@nestjs/common';
import { AsyncLocalStorage } from 'node:async_hooks';
import { AuthUser } from '../modules/auth/types/auth-user.type';

export interface RequestContextData {
  user?: AuthUser;
  requestId?: string;
  tenantId?: string;
}

@Injectable()
export class RequestContextService {
  private readonly als = new AsyncLocalStorage<RequestContextData>();

  run(data: RequestContextData, callback: () => void) {
    this.als.run(data, callback);
  }

  get(): RequestContextData | undefined {
    return this.als.getStore();
  }

  getUser(): AuthUser | undefined {
    return this.als.getStore()?.user;
  }

  getTenantId(): string | undefined {
    return this.als.getStore()?.tenantId;
  }

  getRequestId(): string | undefined {
    return this.als.getStore()?.requestId;
  }
}
