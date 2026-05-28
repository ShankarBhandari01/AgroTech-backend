import { Global, Module } from '@nestjs/common';

import { TelemetryService } from './telemetry.service';
import { LoggerService } from '../logger/logger.service';

@Global()
@Module({
  providers: [TelemetryService, LoggerService],

  exports: [TelemetryService],
})
export class TelemetryModule {}
