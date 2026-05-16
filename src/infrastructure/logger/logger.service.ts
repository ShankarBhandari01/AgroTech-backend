import { Injectable } from '@nestjs/common';
import { PinoLogger } from 'nestjs-pino';

@Injectable()
export class LoggerService {
  constructor(private readonly logger: PinoLogger) {}

  info(message: string, context?: object) {
    this.logger.info(context || {}, message);
  }

  warn(message: string, context?: object) {
    this.logger.warn(context || {}, message);
  }

  error(message: string, trace?: any, context?: object) {
    this.logger.error(
      {
        trace,
        ...context,
      },
      message,
    );
  }
}
