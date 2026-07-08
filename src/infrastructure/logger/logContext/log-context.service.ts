import { Injectable } from '@nestjs/common';
import { RequestContextService } from '../../../common/request-context/request-context.service';

@Injectable()
export class LogContextService {
  constructor(private readonly ctx: RequestContextService) {}

  private getCtxStore() {
    try {
      return this.ctx.getStore();
    } catch {
      return {
        requestId: 'bootstrap',
        tenantId: undefined,
        userId: undefined,
        roleName: '',
      };
    }
  }

  get() {
    const store = this.getCtxStore();

    return {
      requestId: store?.requestId,
      tenantId: store?.tenantId,
      userId: store?.userId,
      role: store?.roleName,
    };
  }
}
