import { Global, Module } from '@nestjs/common';

import { PredictionModule } from '../machine-learning/prediction.module';

import { PredictionProcessor } from './prediction.processor';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { TelemetryModule } from '../../infrastructure/observability/telemetry.module';
import { PredictionProducer } from './prediction.producer';

@Global()
@Module({
  imports: [PredictionModule, TelemetryModule],
  providers: [PredictionProcessor, PredictionProducer, LoggerService],
  exports: [PredictionProducer],
})
export class WorkerModule {}
