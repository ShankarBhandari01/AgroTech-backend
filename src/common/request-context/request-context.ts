import { RequestContextService } from './request-context.service';

class RequestContextProxy {
  private service!: RequestContextService;

  bind(service: RequestContextService) {
    this.service = service;
  }
  private get store() {
    if (!this.service) {
      throw new Error('RequestContext not bound');
    }
    return this.service.getStore();
  }

  user() {
    return this.store?.userId;
  }

  tenantId() {
    return this.store?.tenantId;
  }

  requestId() {
    return this.store?.requestId;
  }

  get() {
    return this.store;
  }
}

export const ctx = new RequestContextProxy();
