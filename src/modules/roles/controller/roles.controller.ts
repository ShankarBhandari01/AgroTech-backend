import {
  Controller,
  Get,
  Post,
  Delete,
  Param,
  Body,
  HttpStatus,
  HttpCode,
  UseGuards,
} from '@nestjs/common';
import { RolesService } from '../service/roles.service';
import { JwtAuthGuard } from '../../../common/guards/auth.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';
import {
  CreatePermissionDto,
  CreateRoleDto,
  CreateModuleDto,
} from '../dto/roles.dto';

@UseGuards(JwtAuthGuard, RolesGuard)
@Controller('/admin-dashboard')
export class RolesController {
  constructor(private readonly rolesService: RolesService) {}

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/roles')
  @HttpCode(HttpStatus.OK)
  async getAllRoles() {
    const roles = await this.rolesService.getAllRoles();
    return {
      message: 'Roles retrieved successfully.',
      data: roles,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/permissions')
  @HttpCode(HttpStatus.OK)
  async getAllPermissions() {
    const permissions = await this.rolesService.getAllPermissions();
    return {
      message: 'Permissions retrieved successfully.',
      data: permissions,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Post('/permissions')
  @HttpCode(HttpStatus.CREATED)
  async createPermission(@Body() dto: CreatePermissionDto) {
    const permission = await this.rolesService.createPermission(
      dto.name,
      dto.description || '',
    );
    return {
      message: 'Permission created successfully.',
      data: permission[0],
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Post('/roles')
  @HttpCode(HttpStatus.CREATED)
  async createRole(@Body() dto: CreateRoleDto) {
    const role = await this.rolesService.createRole(
      dto.name,
      dto.description || '',
    );
    return {
      message: 'Role created successfully.',
      data: role[0],
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/modules')
  @HttpCode(HttpStatus.OK)
  async getModules() {
    const modules = await this.rolesService.getModules();
    return {
      message: 'Modules retrieved successfully.',
      data: modules,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Post('/modules')
  @HttpCode(HttpStatus.CREATED)
  async createModule(@Body() dto: CreateModuleDto) {
    const module = await this.rolesService.createModule(
      dto.name,
      dto.description || '',
    );
    return {
      message: 'Module created successfully. Permissions auto-generated.',
      data: module[0],
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Post('/roles/:roleId/permissions')
  @HttpCode(HttpStatus.CREATED)
  async assignPermissionToRole(
    @Param('roleId') roleId: string,
    @Body('permissionId') permissionId: string,
  ) {
    await this.rolesService.assignPermissionToRole(roleId, permissionId);
    return {
      message: 'Permission assigned to role successfully.',
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Delete('/roles/:roleId/permissions/:permissionId')
  @HttpCode(HttpStatus.OK)
  async revokePermissionFromRole(
    @Param('roleId') roleId: string,
    @Param('permissionId') permissionId: string,
  ) {
    await this.rolesService.revokePermissionFromRole(roleId, permissionId);
    return {
      message: 'Permission revoked from role successfully.',
    };
  }
}
