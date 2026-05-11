import { Injectable } from '@nestjs/common';
import { eq } from 'drizzle-orm';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { users } from '../../infrastructure/database/schema/user.schema';
import { RoleEnum } from '../../common/enums/role.enum';

@Injectable()
export class UserRepository {
  constructor(private readonly database: DrizzleService) {}

  async findByEmail(email: string) {
    return this.database.orm.query.users.findFirst({
      where: eq(users.email, email),
    });
  }

  async findById(id: string) {
    return this.database.orm.query.users.findFirst({
      where: eq(users.id, id),
    });
  }

  async createUser(data: {
    email: string;
    passwordHash: string;
    tenantId: string;
    role: RoleEnum;
  }) {
    const [user] = await this.database.orm
      .insert(users)
      .values({
        email: data.email,
        passwordHash: data.passwordHash,
        tenantId: data.tenantId,
        role: data.role,
      })
      .returning();

    return user;
  }

  createUserTx(
    tx: any,
    data: {
      email: string;
      passwordHash: string;
      tenantId: string;
      role: RoleEnum;
    },
  ) {
    return tx.insert(users).values(data).returning();
  }
}
