import { Module, Global } from '@nestjs/common';
import { AuditLogRepository } from './repository/audit-log.repository';
import { AuditLogService } from './service/audit-log.service';
import { AuditLogInterceptor } from '../../common/interceptors/audit-log.interceptor';

import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Global()
@Module({
  providers: [
    AuditLogRepository,
    AuditLogService,
    AuditLogInterceptor,
    DbExecutorService,
    DrizzleService,
    LoggerService,
  ],
  exports: [AuditLogRepository, AuditLogService, AuditLogInterceptor],
})
export class AuditModule {}
