import { ConflictException, Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RoleDto } from '../../../common/dto/role.dto';
import { roles } from '../../../infrastructure/database/schemas/roles/role.schema';
import { permissions } from '../../../infrastructure/database/schemas/roles/permissions.schema';
import { eq, inArray } from 'drizzle-orm';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { userRoles } from '../../../infrastructure/database/schemas/roles/user.roles';
import { DBTransaction } from '../../../infrastructure/database/types/database.types';
import { RoleEnum } from '../../../common/enums/role.enum';

@Injectable()
export class RoleRepository extends BaseRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {
    super(dbExecutor, dbService, logger);
  }

  async createPermission(data: { name: string; description: string }) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.insert(permissions).values(data).returning();
    });
  }

  async createRole(data: RoleDto) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.insert(roles).values(data).returning();
    });
  }
  async findByName(name: string) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.roles.findFirst({
        where: eq(roles.name, name.toLocaleUpperCase()),
      });
    });
  }

}
