import { Module } from '@nestjs/common';
import { FarmerController } from './controllers/farmer.controller';
import { FarmerService } from './service/farmer.service';
import { FarmerRepository } from './repository/farmer.repository';
import { FarmerUseCase } from './useCases/farmer.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
@Module({
  controllers: [FarmerController],
  providers: [
    FarmerService,
    FarmerRepository,
    FarmerUseCase,
    LoggerService,
    DbExecutorService,
  ],
  exports: [FarmerService, FarmerRepository, FarmerUseCase],
})
export class FarmerModule {}
