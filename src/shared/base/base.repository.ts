import { ConflictException, Injectable } from '@nestjs/common';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { eq, and, inArray } from 'drizzle-orm';
import { roles } from '../../infrastructure/database/schemas/roles/role.schema';
import { users } from '../../infrastructure/database/schemas/users/user.schema';
import { DBTransaction } from '../../infrastructure/database/types/database.types';
import { RoleEnum } from '../../common/enums/role.enum';
import { userRoles } from '../../infrastructure/database/schemas/roles/user.roles';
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
    },
  ): Promise<any> {
    const [user] = await tx.insert(users).values(data).returning();
    return user;
  }

  async assignRolesTx(
    tx: DBTransaction,
    userId: string,
    roleNames: RoleEnum[],
  ) {
    const rolesnames = await tx
      .select()
      .from(roles)
      .where(inArray(roles.name, roleNames));

    if (rolesnames.length !== roleNames.length) {
      throw new ConflictException('One or more roles do not exist');
    }
    await tx.insert(userRoles).values(
      rolesnames.map((role: any) => ({
        userId,
        roleId: role.id,
      })),
    );
  }
}
