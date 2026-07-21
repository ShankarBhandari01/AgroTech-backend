import { Injectable } from '@nestjs/common';
import { RolePermissionRepository } from '../repository/role.permission.repository';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';

@Injectable()
export class AssignPermissionsToRoleUseCase {
  constructor(
    private readonly repository: RolePermissionRepository,
    private readonly redis: RedisService,
  ) {}

  private async invalidateAllActiveSessions() {
    try {
      const keys = await this.redis.keys(`${REDIS_KEYS.USER_SESSION}:*`);
      if (keys && keys.length > 0) {
        for (const k of keys) {
          await this.redis.delete(k);
        }
      }
    } catch (err) {
      console.error('[AssignPermissionsToRoleUseCase] Invalidation failed:', err);
    }
  }

  async executeAssign(roleId: string, permissionIds: string[]): Promise<void> {
    await this.repository.assignPermissions(roleId, permissionIds);
    await this.invalidateAllActiveSessions();
  }
  async executeRemove(roleId: string, permissionIds: string[]) {
    await this.repository.removePermissions(roleId, permissionIds);
    await this.invalidateAllActiveSessions();
  }
  
  async executeGet(roleId: string) {
    return this.repository.getPermissions(roleId);
  }
}
