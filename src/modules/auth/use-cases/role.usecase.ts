import { Injectable } from '@nestjs/common';
import { RoleRepository } from '../repository/role.repository';
import { PermissionDto } from '../../../common/dto/permission.dto';
import { RoleDto } from '../../../common/dto/role.dto';

@Injectable()
export class RoleUseCase {
  constructor(
    private readonly roleRepository: RoleRepository,
  ) {}

  async createPermission(permission: PermissionDto) {
    return await this.roleRepository.createPermission(permission);
  }

  async getPermissionByName(permissionName: string) {
    // Implement the logic to retrieve a permission by name
  }
  async createRole(role: RoleDto) {
    return await this.roleRepository.createRole(role);
  }

  async getRoleByName(roleName: string) {
    return await this.roleRepository.findByName(roleName);
  }
}
