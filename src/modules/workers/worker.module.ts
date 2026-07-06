import { Module } from '@nestjs/common';

import { PredictionModule } from '../machine-learning/prediction.module';

import { PredictionProcessor } from './prediction.processor';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { TelemetryModule } from '../../infrastructure/observability/telemetry.module';

@Module({
  imports: [PredictionModule, TelemetryModule],

  providers: [PredictionProcessor, LoggerService],
})
export class WorkerModule {}
