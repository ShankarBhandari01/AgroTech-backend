import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RoleDto } from '../../../common/dto/role.dto';
import { roles } from '../../../infrastructure/database/schema/role.schema';
import { permissions } from '../../../infrastructure/database/schema/permissions.schema';
import { eq, inArray, and } from 'drizzle-orm';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { RolePermissionRepository } from '../repository/role.permission.repository';
import { rolePermissions } from '../../../infrastructure/database/schema/role.permission.schema';

@Injectable()
export class RoleRepository
  extends BaseRepository
{
  constructor(
    private readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {
    super(dbService, logger);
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
        where: eq(roles.name, name),
      });
    });
  }
  async findById(id: string) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.roles.findFirst({
        where: eq(roles.id, id),
      });
    });
  }
}
