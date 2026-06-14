import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Injectable()
export class BaseRepository {
  constructor(
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {}
}
