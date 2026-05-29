import { Injectable } from '@nestjs/common';

import { LoggerService } from '../logger/logger.service';
import { mapDatabaseError } from '../../common/custom exceptions/db-error.mapper';

@Injectable()
export class DbExecutorService {
  constructor(private readonly logger: LoggerService) {}

  async execute<T>(operation: () => Promise<T>): Promise<T> {
    try {
      return await operation();
    } catch (error) {
      this.logger.error('Database operation failed', error);
      mapDatabaseError(error);
    }
  }
}
