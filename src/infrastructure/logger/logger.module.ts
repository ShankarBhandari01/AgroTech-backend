import { Global, Module } from '@nestjs/common';
import { LoggerModule as PinoModule } from 'nestjs-pino';
import { LogContextService } from './logContext/log-context.service';
import { createLoggerConfig } from './logger.config.factory';
import { LogContextModule } from './logContext/log-context.module';
import { LoggerService } from './logger.service';

@Global()
@Module({
  imports: [
    LogContextModule,
    PinoModule.forRootAsync({
      inject: [LogContextService],
      useFactory: (logContext: LogContextService) =>
        createLoggerConfig(logContext),
    }),
  ],
  providers: [LogContextService, LoggerService],
  exports: [PinoModule, LoggerModule, LoggerService],
})
export class LoggerModule {}
