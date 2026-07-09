import { Module } from '@nestjs/common';
import { FarmerController } from './controllers/farmer.controller';
import { FarmerService } from './service/farmer.service';
import { FarmerRepository } from './repository/farmer.repository';
import { FarmerUseCase } from './useCases/farmer.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { RegisterUserUseCase } from '../auth/use-cases/register-user.usecase';
import { RoleRepository } from '../auth/repository/role.repository';
import { UserRepository } from '../auth/repository/user.repository';
import { TenantRepository } from '../tenant/repository/tenant.repository';
import { PasswordService } from '../../common/utils/password.util';
@Module({
  controllers: [FarmerController],
  providers: [
    FarmerService,
    FarmerRepository,
    FarmerUseCase,
    LoggerService,
    DbExecutorService,
    RegisterUserUseCase,
    RoleRepository,
    UserRepository,
    TenantRepository,
    PasswordService,
  ],
  exports: [FarmerService, FarmerRepository, FarmerUseCase],
})
export class FarmerModule {}
