import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { permissions } from '../../../infrastructure/database/schemas/roles/permissions.schema';
import { eq, inArray, and } from 'drizzle-orm';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { RolePermissionRepository } from '../repository/role.permission.repository';
import { rolePermissions } from '../../../infrastructure/database/schemas/roles/role.permission.schema';

@Injectable()
export class RolePermissionRepositoryImpl implements RolePermissionRepository {
  constructor(
    private readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {}
  async assignPermissions(
    roleId: string,
    permissionIds: string[],
  ): Promise<void> {
    await this.dbExecutor.execute(async () => {
      const existing = await this.dbService.db
        .select()
        .from(rolePermissions)
        .where(eq(rolePermissions.roleId, roleId));

      const existingPermissionIds = new Set(
        existing.map((p) => p.permissionId),
      );

      const newPermissions = permissionIds
        .filter((id) => !existingPermissionIds.has(id))
        .map((permissionId) => ({
          roleId,
          permissionId,
        }));

      if (newPermissions.length > 0) {
        await this.dbService.db.insert(rolePermissions).values(newPermissions);
      }
    });
  }
  async removePermissions(
    roleId: string,
    permissionIds: string[],
  ): Promise<void> {
    await this.dbExecutor.execute(async () => {
      await this.dbService.db
        .delete(rolePermissions)
        .where(
          and(
            eq(rolePermissions.roleId, roleId),
            inArray(rolePermissions.permissionId, permissionIds),
          ),
        );
    });
  }
  async getPermissions(roleId: string): Promise<string[]> {
    return this.dbExecutor.execute(async () => {
      const result = await this.dbService.db
        .select({
          name: permissions.name,
        })
        .from(rolePermissions)
        .innerJoin(
          permissions,
          eq(rolePermissions.permissionId, permissions.id),
        )
        .where(eq(rolePermissions.roleId, roleId));

      return result.map((p) => p.name);
    });
  }
}
