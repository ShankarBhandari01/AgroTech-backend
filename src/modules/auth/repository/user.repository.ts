import { Injectable, ServiceUnavailableException } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { users } from '../../../infrastructure/database/schema/user.schema';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { User } from '../../../common/types/user-type';
import { Role } from '../../../common/types/role.type';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { roles } from '../../../infrastructure/database/schema/role.schema';
@Injectable()
export class UserRepository extends BaseRepository {
  constructor(
    private readonly loggerService: LoggerService,
    private readonly dbService: DrizzleService,
    private readonly dbExecutor: DbExecutorService,
  ) {
    super(dbExecutor, dbService, loggerService);
  }

  async findByEmail(email: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: eq(users.email, email),
      });
    });
  }

  async findRoleById(id: string) {
    return await this.dbService.db.query.roles.findFirst({
      where: eq(roles.id, id),
    });
  }

  async createUser(data: {
    email: string;
    passwordHash: string;
    tenantId: string;
    role: Role;
  }) {
    const [user] = await this.dbService.db
      .insert(users)
      .values({
        email: data.email,
        passwordHash: data.passwordHash,
        tenantId: data.tenantId,
        roleId: data.role.id,
      })
      .returning();

    return user;
  }

  async createUserTx(
    tx: any,
    data: {
      email: string;
      passwordHash: string;
      tenantId: string;
      roleId: string;
    },
  ) {
    return await tx.insert(users).values(data).returning();
  }
}
