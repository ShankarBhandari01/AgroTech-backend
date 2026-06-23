import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { eq, and } from 'drizzle-orm';
import { roles } from '../../infrastructure/database/schema/role.schema';
import { users } from '../../infrastructure/database/schema/user.schema';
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

  async createUserTx(
    tx: any,
    data: {
      firstName: string;
      lastName: string;
      address: string;
      email: string;
      phone: string;
      passwordHash: string;
      tenantId: string;
      roleId: string;
    },
  ): Promise<any> {
    return await tx.insert(users).values(data).returning();
  }
}
