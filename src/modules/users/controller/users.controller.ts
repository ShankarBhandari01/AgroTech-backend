import {
  Controller,
  Get,
  Post,
  Patch,
  Delete,
  Param,
  Body,
  Query,
  HttpStatus,
  HttpCode,
  UseGuards,
} from '@nestjs/common';
import { UsersService } from '../service/users.service';
import { JwtAuthGuard } from '../../../common/guards/auth.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';
import { AdminUpdateUserDto, AdminUpdateUserStatusDto } from '../dto/users.dto';
import { RegisterDto } from '../../../common/dto/register.dto';
import { PermissionsGuard } from '../../../common/guards/permissions.guard';
import { Permissions } from '../../../common/decorators/permissions.decorator';
import { PermissionEnum } from '../../../common/enums/permission.enum';

@UseGuards(JwtAuthGuard, RolesGuard, PermissionsGuard)
@Controller('/admin-dashboard')
export class UsersController {
  constructor(private readonly usersService: UsersService) {}

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_READ)
  @Get('/users')
  @HttpCode(HttpStatus.OK)
  async getAllUsers(
    @Query('status') status?: string,
    @Query('page') page?: string,
    @Query('limit') limit?: string,
    @Query('search') search?: string,
  ) {
    const pageNum = page ? parseInt(page, 10) : 1;
    const limitNum = limit ? parseInt(limit, 10) : 10;
    const result = await this.usersService.getAllUsers(
      status,
      pageNum,
      limitNum,
      search,
    );
    return {
      message: 'Users retrieved successfully.',
      data: result.data,
      pagination: result.pagination,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_READ)
  @Get('/users/:id')
  @HttpCode(HttpStatus.OK)
  async getUserById(@Param('id') id: string) {
    const user = await this.usersService.getUserById(id);
    return {
      message: 'User retrieved successfully.',
      data: user,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_MANAGE)
  @Post('/users')
  @HttpCode(HttpStatus.CREATED)
  async createUser(@Body() dto: RegisterDto<any>) {
    const user = await this.usersService.createUser(dto);
    return {
      message: 'User created successfully.',
      data: user,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_MANAGE)
  @Patch('/users/:id')
  @HttpCode(HttpStatus.OK)
  async updateUser(@Param('id') id: string, @Body() dto: AdminUpdateUserDto) {
    const user = await this.usersService.updateUser(id, dto);
    return {
      message: 'User updated successfully.',
      data: user,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_MANAGE)
  @Patch('/users/:id/status')
  @HttpCode(HttpStatus.OK)
  async updateUserStatus(
    @Param('id') id: string,
    @Body() dto: AdminUpdateUserStatusDto,
  ) {
    const user = await this.usersService.updateUserStatus(id, dto);
    return {
      message: 'User status updated successfully.',
      data: user,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.USERS_MANAGE)
  @Delete('/users/:id')
  @HttpCode(HttpStatus.OK)
  async deleteUser(@Param('id') id: string) {
    await this.usersService.deleteUser(id);
    return {
      message: 'User deleted successfully.',
    };
  }

/*   @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.ROLES_READ)
  @Get('/roles')
  @HttpCode(HttpStatus.OK)
  async getRoles() {
    const roles = await this.usersService.getAllRoles();
    return {
      message: 'Roles fetched successfully.',
      data: roles,
    };
  } */

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.EXTENSION_WORKER, RoleEnum.OFFICE_USER, RoleEnum.OWNER)
  @Permissions(PermissionEnum.FARMERS_READ)
  @Get('/farmers/ranked')
  @HttpCode(HttpStatus.OK)
  async getRankedFarmers(
    @Query('lga') lga?: string,
    @Query('status') status?: string,
    @Query('page') page?: string,
    @Query('limit') limit?: string,
    @Query('isHighRisk') isHighRisk?: string,
  ) {
    const pageNum = page ? parseInt(page, 10) : 1;
    const limitNum = limit ? parseInt(limit, 10) : 10;
    const isHighRiskBool = isHighRisk === 'true';
    const result = await this.usersService.getRankedFarmers(
      lga,
      status,
      pageNum,
      limitNum,
      isHighRiskBool,
    );
    return {
      message: 'Ranked farmers retrieved successfully.',
      data: result.data,
      pagination: result.pagination,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Permissions(PermissionEnum.FARMERS_REVIEW)
  @Patch('/farmers/:id/review')
  @HttpCode(HttpStatus.OK)
  async reviewFarmer(
    @Param('id') id: string,
    @Body('status') status: string,
    @Body('reason') reason?: string,
  ) {
    const result = await this.usersService.reviewFarmer(id, status, reason);
    return {
      message: `Farmer ${status.toLowerCase()} successfully.`,
      data: result,
    };
  }
}
