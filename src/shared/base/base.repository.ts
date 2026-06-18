import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { eq, and } from 'drizzle-orm';
import { roles } from '../../infrastructure/database/schema/role.schema';

@Injectable()
export class BaseRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {}
  async findRoleById(id: string) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.roles.findFirst({
        where: eq(roles.id, id),
      });
    });
  }
}
