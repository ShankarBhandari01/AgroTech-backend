import { PredictionService } from './service/prediction.service';
import { PredictionController } from './controller/prediction.controller';
import { Module } from '@nestjs/common';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { PredictUseCase } from './use-cases/predict.usecase';
import { PredictionProducer } from '../workers/prediction.producer';
import { PredictionFeatureBuilder } from './feature-engineering/mapper/farmer-to-predict-dto.mapper';
import { FarmerRepository } from '../farmers/repository/farmer.repository';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { MLService } from '../../integrations/ML/ML.client';
import { WeatherService } from '../weather/service/weather.service';
import { PredictionListener } from './events/prediction.listener';
import { PredictionRepository } from './repository/prediction.repository';
import { MLHealthMonitor } from './service/ml-health-monitor.service';
import { BatchInferenceCronService } from './service/batch-inference.cron.service';
import { TenantModule } from '../tenant/tenant.module';

@Module({
  imports: [TenantModule],
  controllers: [PredictionController],

  providers: [
    PredictionService,
    MLService,
    LoggerService,
    PredictUseCase,
    PredictionFeatureBuilder,
    FarmerRepository,
    DbExecutorService,
    DrizzleService,
    WeatherService,
    PredictionListener,
    PredictionRepository,
    PredictionProducer,
    MLHealthMonitor,
    BatchInferenceCronService,
  ],

  exports: [PredictionService, MLHealthMonitor, PredictionRepository],
})
export class PredictionModule {}
