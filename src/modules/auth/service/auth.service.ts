import {
  ConflictException,
  Injectable,
  InternalServerErrorException,
} from '@nestjs/common';
import { LoginDto } from '../../../common/dto/login.dto';
import { RegisterDto } from '../../../common/dto/register.dto';
import { RegisterUserUseCase } from '../use-cases/register-user.usecase';
import { LoginUserUseCase } from '../use-cases/login.usecase';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RoleUseCase } from '../use-cases/role.usecase';
import { RoleDto } from '../../../common/dto/role.dto';
import { AssignPermissionsToRoleUseCase } from '../use-cases/assign-permissions-to-role.usecase';
import { rolePermissions } from '../../../infrastructure/database/schema/role.permission.schema';
import { AssignPermissionsDto } from '../../../common/dto/assign.permissions.dto';
import { Role } from '../../../common/types/role.type';
import { Trace } from '../../../common/decorators/trace.decorator';
import { BaseService } from '../../../shared/base/base.service';

@Injectable()
export class AuthService extends BaseService {
  constructor(
    readonly assignPermissionsToRoleUseCase: AssignPermissionsToRoleUseCase,
    readonly registerUseCase: RegisterUserUseCase,
    readonly loginUseCase: LoginUserUseCase,
    readonly roleUseCase: RoleUseCase,
    readonly logger: LoggerService,
  ) {
    super(registerUseCase, loginUseCase, logger);
  }

  @Trace('AuthService.createRole')
  async createRole(role: RoleDto): Promise<{
    id: string;
    tenantId: string;
    name: string;
    description: string;
  }> {
    return await this.roleUseCase.createRole(role);
  }

  @Trace('AuthService.createPermission')
  async createPermission(permission: {
    name: string;
    description: string;
  }): Promise<{
    id: string;
    name: string;
    description: string;
  }> {
    return await this.roleUseCase.createPermission(permission);
  }

  @Trace('AuthService.assignPermissionsToRole')
  async assignPermissionsToRole(
    roleId: any,
    rolePermissions: AssignPermissionsDto,
  ) {
    return await this.assignPermissionsToRoleUseCase.executeAssign(
      roleId,
      rolePermissions.permissions,
    );
  }
}
