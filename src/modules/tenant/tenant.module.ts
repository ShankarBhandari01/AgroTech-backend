import { Module } from '@nestjs/common';
import { TenantController } from './tenant.controller';
import { TenantService } from './tenant.service';
import { TenantRepository } from './repository/tenant.repository';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Module({
  controllers: [TenantController],
  providers: [TenantService, TenantRepository, LoggerService],
})
export class TenantModule {}
