import { Injectable } from '@nestjs/common';
import { PinoLogger } from 'nestjs-pino';

@Injectable()
export class LoggerService {
  constructor(private readonly logger: PinoLogger) {}

  info(msg: string, data: any | {}) {
    this.logger.info(msg, data);
  }

  warn(msg: string) {
    this.logger.warn(msg);
  }

  error(msg: string, err?: any) {
    this.logger.error({ err }, msg);
  }
}
