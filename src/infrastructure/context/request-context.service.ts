import { Injectable } from '@nestjs/common';
import { AsyncLocalStorage } from 'node:async_hooks';
import { AuthUser } from '../../modules/auth/types/auth-user.type';

export interface RequestContextData {
  user?: AuthUser;
  requestId: string;
  tenantId?: string;
}

@Injectable()
export class RequestContextService {
  private readonly als = new AsyncLocalStorage<RequestContextData>();

  run<T>(data: RequestContextData, callback: () => T): T {
    return this.als.run(data, callback);
  }

  private getStore(): RequestContextData | undefined {
    return this.als.getStore();
  }

  get(): RequestContextData {
    const store = this.getStore();

    if (!store) {
      throw new Error('RequestContext not initialized (ALS missing)');
    }

    return store;
  }

  getUser(): AuthUser | undefined {
    return this.get().user;
  }

  setUser(user: AuthUser): void {
    const store = this.get();
    store.user = user;
  }

  getTenantId(): string | undefined {
    return this.get()?.tenantId;
  }

  setTenantId(tenantId: string): void {
    const store = this.get();
    store.tenantId = tenantId;
  }

  getRequestId(): string {
    return this.get().requestId;
  }
}
