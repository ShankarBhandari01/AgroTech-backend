import { Injectable } from '@nestjs/common';
import { RolePermissionRepository } from '../repository/role.permission.repository';

@Injectable()
export class AssignPermissionsToRoleUseCase {
  constructor(
    private readonly repository: RolePermissionRepository,
  ) {}

  async executeAssign(roleId: string, permissionIds: string[]): Promise<void> {
    await this.repository.assignPermissions(roleId, permissionIds);
  }
  async executeRemove(roleId: string, permissionIds: string[]) {
    await this.repository.removePermissions(roleId, permissionIds);
  }
  
  async executeGet(roleId: string) {
    return this.repository.getPermissions(roleId);
  }
}
