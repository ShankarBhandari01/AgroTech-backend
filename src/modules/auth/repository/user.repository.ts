import { Injectable, ServiceUnavailableException } from '@nestjs/common';
import { eq, and } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { users } from '../../../infrastructure/database/schemas/users/user.schema';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { User } from '../../../common/types/user-type';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { roles } from '../../../infrastructure/database/schemas/roles/role.schema';
import { RoleEnum } from '../../../common/enums/role.enum';
import { CreateFarmerDto } from '../../farmers/dto/create.farmer.dto';
import { farmersProfiles } from '../../../infrastructure/database/schemas/users/farmer.schema';

const joins = {
  tenant: true,
  roles: {
    with: {
      role: {
        with: {
          rolePermissions: {
            with: {
              permission: true,
            },
          },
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
  async findByEmail(email: string, tenantId: string): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: and(
          eq(users.email, email.toLocaleLowerCase()),
          eq(users.tenantId, tenantId),
        ),
        with: joins,
      });
    });
  }

  async findUserByPhoneNumber(
    phone: string,
    tenants: string,
  ): Promise<User | null> {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.users.findFirst({
        where: and(eq(users.phone, phone), eq(users.tenantId, tenants)),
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
  }) {
    const [user] = await this.dbService.db
      .insert(users)
      .values(data)
      .returning();

    return user;
  }

  async createProfileTx(tx: any, data: any, profileType: string) {
    switch (profileType) {
      case RoleEnum.FARMER:
        const [profile] = await tx
          .insert(farmersProfiles)
          .values(data)
          .returning();
        return profile;
        break;
      case RoleEnum.OFFICE_USER:
        break;
      case RoleEnum.EXTENSION_WORKER:
        break;
    }
  }
}
