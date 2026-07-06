import { PredictionService } from './service/prediction.service';
import { PredictionController } from './controller/prediction.controller';
import { Module } from '@nestjs/common';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { PredictUseCase } from './use-cases/predict.usecase';
import { PredictionProducer } from './use-cases/prediction.producer';
import { PredictionFeatureBuilder } from './feature-engineering/mapper/farmer-to-predict-dto.mapper';
import { FarmerRepository } from '../farmers/repository/farmer.repository';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { MLService } from '../../integrations/ML/ML.client';

@Module({
  controllers: [PredictionController],

  providers: [
    PredictionService,
    MLService,
    LoggerService,
    PredictUseCase,
    PredictionProducer,
    PredictionFeatureBuilder,
    FarmerRepository,
    DbExecutorService,
    DrizzleService,
  ],

  exports: [PredictionService],
})
export class PredictionModule {}
