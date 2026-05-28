import { Module } from '@nestjs/common';

import { AiModule } from '../ai/ai.module';

import { PredictionProcessor } from './prediction.processor';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { TelemetryModule } from '../../infrastructure/observability/telemetry.module';

@Module({
  imports: [AiModule, TelemetryModule],

  providers: [PredictionProcessor, LoggerService],
})
export class WorkerModule {}
