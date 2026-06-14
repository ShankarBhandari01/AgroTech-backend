import { Injectable, ServiceUnavailableException } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { users } from '../../../infrastructure/database/schema/user.schema';
import { RoleEnum } from '../../../common/enums/role.enum';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { User } from '../../../common/types/user-type';
import { Role } from '../../../common/types/role.type';
@Injectable()
export class UserRepository {
  constructor(
    private readonly dbService: DrizzleService,
    private readonly dbExecutor: DbExecutorService,
  ) {}

  async findByEmail(email: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: eq(users.email, email),
      });
    });
  }

  async findById(id: string) {
    return await this.dbService.db.query.users.findFirst({
      where: eq(users.id, id),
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
