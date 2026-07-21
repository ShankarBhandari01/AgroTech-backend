import { Injectable } from '@nestjs/common';
import { Trace } from '../../../common/decorators/trace.decorator';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { RoleRepository } from '../../auth/repository/role.repository';
import { AssignPermissionsToRoleUseCase } from '../../auth/use-cases/assign-permissions-to-role.usecase';

@Injectable()
export class RolesService {
  constructor(
    private readonly roleRepository: RoleRepository,
    private readonly requestContext: RequestContextService,
    private readonly assignPermissionsUseCase: AssignPermissionsToRoleUseCase,
  ) {}

  @Trace('RolesService.getAllRoles')
  async getAllRoles() {
    const tenantId = this.requestContext.getStore()?.tenantId;
    return this.roleRepository.getAllRoles(tenantId);
  }

  @Trace('RolesService.getAllPermissions')
  async getAllPermissions() {
    const tenantId = this.requestContext.getStore()?.tenantId;
    return this.roleRepository.getAllPermissions(tenantId);
  }

  @Trace('RolesService.getModules')
  async getModules() {
    const tenantId = this.requestContext.getStore()?.tenantId;
    return this.roleRepository.getModules(tenantId);
  }

  @Trace('RolesService.createModule')
  async createModule(name: string, description: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    if (!tenantId) throw new Error('Tenant ID not found');
    const module = await this.roleRepository.createModule({ name, description, tenantId } as any);
    // After creating a module, we trigger getAllPermissions to auto-seed its new permissions
    await this.roleRepository.getAllPermissions(tenantId);
    return module;
  }

  @Trace('RolesService.createPermission')
  async createPermission(name: string, description: string) {
    return this.roleRepository.createPermission({ name, description });
  }

  @Trace('RolesService.assignPermissionToRole')
  async assignPermissionToRole(roleId: string, permissionId: string) {
    return this.assignPermissionsUseCase.executeAssign(roleId, [permissionId]);
  }

  @Trace('RolesService.revokePermissionFromRole')
  async revokePermissionFromRole(roleId: string, permissionId: string) {
    return this.assignPermissionsUseCase.executeRemove(roleId, [permissionId]);
  }

  @Trace('RolesService.createRole')
  async createRole(name: string, description: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    if (!tenantId) {
      throw new Error('Tenant ID not found in context');
    }
    return this.roleRepository.createRole({ name, description, tenantId } as any);
  }
}
