import {
  ConflictException,
  Injectable,
  InternalServerErrorException,
} from '@nestjs/common';
import { LoginDto } from '../../common/dto/login.dto';
import { RegisterDto } from '../../common/dto/register.dto';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { LoginUserUseCase } from './use-cases/login.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { RoleUseCase } from './use-cases/role.usecase';
import { RoleDto } from '../../common/dto/role.dto';
import { AssignPermissionsToRoleUseCase } from '../auth/use-cases/assign-permissions-to-role.usecase';
import { rolePermissions } from '../../infrastructure/database/schema/role.permission.schema';
import { AssignPermissionsDto } from '../../common/dto/assign.permissions.dto';
import { Role } from '../../common/types/role.type';

@Injectable()
export class AuthService {
  constructor(
    private readonly assignPermissionsToRoleUseCase: AssignPermissionsToRoleUseCase,
    private readonly registerUseCase: RegisterUserUseCase,
    private readonly loginUseCase: LoginUserUseCase,
    private readonly roleUseCase: RoleUseCase,
    private readonly logger: LoggerService,
  ) {}
  async register(dto: RegisterDto): Promise<{
    id: string;
    email: string;
    tenantId: string;
    slug: string;
  }> {
    try {
      const { user, tenant } = await this.registerUseCase.execute(dto);
      return {
        id: user.id,
        email: user.email,
        tenantId: tenant.id,
        slug: tenant.slug,
      };
    } catch (error) {
      this.logger.error('Registration error:', error);
      if (error instanceof ConflictException) throw error;
      throw new InternalServerErrorException('Registration failed');
    }
  }

  async login(dto: LoginDto): Promise<{
    accessToken: string;
    refreshToken: string;
    user: {
      id: string;
      email: string;
      role: Role;
    };
  }> {
    return this.loginUseCase.execute(dto.email, dto.password);
  }

  async createRole(role: RoleDto): Promise<{
    id: string;
    tenantId: string;
    name: string;
    description: string;
  }> {
    return await this.roleUseCase.createRole(role);
  }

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
