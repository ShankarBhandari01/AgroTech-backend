import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';

@Injectable()
export class ExtensionWorkerRepository extends BaseRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {
    super(dbExecutor, dbService, logger);
  }
  async createProfileTx(tx: any, data) {}
}
