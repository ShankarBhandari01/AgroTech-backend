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
import { ALL_PERMISSIONS, RESOURCES, ACTIONS } from '../../../common/constants/permissions';
import { modules } from '../../../infrastructure/database/schemas/roles/modules.schema';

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

  async getAllRoles(tenantId: string) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.query.roles.findMany({
        where: eq(roles.tenantId, tenantId),
        with: {
          rolePermissions: {
            with: {
              permission: true,
            },
          },
        },
      });
    });
  }

  async getModules(tenantId?: string) {
    return this.dbExecutor.execute(async () => {
      let query = this.dbService.db.select().from(modules);
      if (tenantId) {
        query = query.where(eq(modules.tenantId, tenantId)) as any;
      }
      return query;
    });
  }

  async createModule(data: { name: string; description: string; tenantId: string }) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db.insert(modules).values(data).returning();
    });
  }

  async getAllPermissions(tenantId?: string) {
    return this.dbExecutor.execute(async () => {
      // Get base resources and dynamically created modules
      const baseResources = RESOURCES as readonly string[];
      
      const dbModules = await this.getModules(tenantId);
      const dynamicResources = dbModules.map(m => m.name.toLowerCase());
      
      const allResources = Array.from(new Set([...baseResources, ...dynamicResources]));

      // Build expected permissions array
      const expectedPermissions: { name: string; description: string }[] = [];
      allResources.forEach(resource => {
        ACTIONS.forEach(action => {
          expectedPermissions.push({
            name: `${resource}:${action}`,
            description: action === 'manage' ? `Full access to all ${resource} operations` : `Can ${action} ${resource}s`
          });
        });
      });

      let existingPermissions = await this.dbService.db.select().from(permissions);
      const existingNames = new Set(existingPermissions.map(p => p.name));

      const missingPermissions = expectedPermissions.filter(p => !existingNames.has(p.name));

      if (missingPermissions.length > 0) {
        // Insert missing permissions
        await this.dbService.db.insert(permissions).values(missingPermissions).onConflictDoNothing();
        // Fetch again to get the inserted rows with their UUIDs
        existingPermissions = await this.dbService.db.select().from(permissions);
      }

      return existingPermissions;
    });
  }
}
