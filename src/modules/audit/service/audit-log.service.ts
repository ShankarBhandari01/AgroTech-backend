import { Injectable } from '@nestjs/common';
import { AuditLogRepository } from '../repository/audit-log.repository';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { Trace } from '../../../common/decorators/trace.decorator';

@Injectable()
export class AuditLogService {
  constructor(
    private readonly auditRepository: AuditLogRepository,
    private readonly requestContext: RequestContextService,
  ) {}

  @Trace('AuditLogService.log')
  async log(data: {
    userId?: string;
    tenantId?: string;
    action: string;
    resource: string;
    featureKey?: string;
    resourceId?: string;
    details?: any;
    status?: string;
    ipAddress?: string;
    userAgent?: string;
  }) {
    const store = this.requestContext.getStore();
    const tenantId = data.tenantId || store?.tenantId;
    const userId = data.userId || store?.userId;

    if (!tenantId) return null;

    return this.auditRepository.createLog({
      ...data,
      tenantId,
      userId,
    });
  }

  @Trace('AuditLogService.getAuditLogs')
  async getAuditLogs(params: {
    userId?: string;
    action?: string;
    resource?: string;
    page?: number;
    limit?: number;
  }) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    if (!tenantId) return { data: [], pagination: { total: 0, page: 1, limit: 15, totalPages: 1 } };
    return this.auditRepository.getAuditLogs(tenantId, params);
  }

  @Trace('AuditLogService.getUserActivity')
  async getUserActivity(userId: string, limit = 20) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    if (!tenantId) return [];
    return this.auditRepository.getUserActivity(tenantId, userId, limit);
  }
}
