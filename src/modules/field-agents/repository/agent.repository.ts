import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';

@Injectable()
export class AgentRepository extends BaseRepository {
  constructor(
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {
    super(dbService, logger);
  }
}
