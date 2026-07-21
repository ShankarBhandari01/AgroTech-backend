import { Module } from '@nestjs/common';
import { TenantController } from './tenant.controller';
import { TenantService } from './tenant.service';
import { TenantRepository } from './repository/tenant.repository';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { TenantUsecase } from './tenantUsecase/tenant-usecase';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { PasswordService } from '../../common/utils/password.util';

@Module({
  controllers: [TenantController],
  providers: [
    TenantService,
    TenantRepository,
    LoggerService,
    TenantUsecase,
    DbExecutorService,
    PasswordService,
  ],
  exports: [TenantRepository],
})
export class TenantModule {}
