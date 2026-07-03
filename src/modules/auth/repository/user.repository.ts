import { Injectable, ServiceUnavailableException } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { users } from '../../../infrastructure/database/schema/user.schema';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { User } from '../../../common/types/user-type';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { roles } from '../../../infrastructure/database/schema/role.schema';

const joins = {
  tenant: true,
  role: {
    with: {
      rolePermissions: {
        with: {
          permission: true,
        },
      },
    },
  },
};

@Injectable()
export class UserRepository extends BaseRepository {
  constructor(
    readonly loggerService: LoggerService,
    readonly dbService: DrizzleService,
    readonly dbExecutor: DbExecutorService,
  ) {
    super(dbExecutor, dbService, loggerService);
  }
  async findById(id: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: eq(users.id, id),
        with: joins,
      });
    });
  }
  async findByEmail(email: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: eq(users.email, email.toLocaleLowerCase()),
        with: joins,
      });
    });
  }

  async findUserByPhoneNumber(phone: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: eq(users.phone, phone),
      });
    });
  }
  async findRoleById(id: string) {
    return await this.dbService.db.query.roles.findFirst({
      where: eq(roles.id, id),
    });
  }

  async createUser(data: {
    firstName: string;
    lastName: string;
    address: string;
    email: string;
    phone: string;
    passwordHash: string;
    tenantId: string;
    roleId: string;
  }) {
    const [user] = await this.dbService.db
      .insert(users)
      .values(data)
      .returning();

    return user;
  }
}
