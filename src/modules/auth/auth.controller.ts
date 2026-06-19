import {
  Body,
  Controller,
  Get,
  Post,
  Req,
  Param,
  Res,
  UseGuards,
  HttpStatus,
  HttpCode,
} from '@nestjs/common';

import type { FastifyReply, FastifyRequest } from 'fastify';

import { LoginDto } from '../../common/dto/login.dto';
import { AuthService } from './auth.service';
import { Roles, Public } from '../../common/decorators/roles.decorator';
import { Permissions } from '../../common/decorators/permissions.decorator';
import { RolesGuard } from '../../common/guards/roles.guard';
import { TenantGuard } from '../../common/guards/tanant.guard';
import { RegisterDto } from '../../common/dto/register.dto';
import { RoleDto } from '../../common/dto/role.dto';
import { PermissionDto } from '../../common/dto/permission.dto';
import { AssignPermissionsDto } from '../../common/dto/assign.permissions.dto';
import { JwtAuthGuard } from '../../common/guards/auth.guard';
import { PermissionsGuard } from '../../common/guards/permissions.guard';

@Controller('/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @HttpCode(HttpStatus.CREATED)
  @Post('/create-permission')
  async createPermission(
    @Body() permission: PermissionDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const savedPermission = await this.authService.createPermission(permission);

    response.send({
      message: 'Permission created successfully',
      permission: savedPermission,
    });
  }

  @HttpCode(HttpStatus.CREATED)
  @Post('/create-role')
  async createRole(
    @Body() role: RoleDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const savedRole = await this.authService.createRole(role);
    response.send({
      message: 'Role created successfully',
      role: savedRole,
    });
  }

  @HttpCode(HttpStatus.CREATED)
  @Post('/roles/:roleId/permissions')
  async assignPermissionToRole(
    @Param('roleId') roleId: string,
    @Body() dto: AssignPermissionsDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const savedRole = await this.authService.assignPermissionsToRole(
      roleId,
      dto,
    );

    response.send({
      message: 'Permission assigned to role successfully',
      role: savedRole,
    });
  }

  @Public()
  @Post('/register-tenant')
  async register(
    @Body() dto: RegisterDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const user = await this.authService.register(dto);

    response.send({
      message: 'Registration successful',
      user,
    });
  }
  @Public()
  @Post('/login')
  async login(
    @Body() dto: LoginDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const tokens = await this.authService.login(dto);

    response.setCookie('accessToken', tokens.accessToken, {
      httpOnly: true,
      secure: process.env.NODE_ENV === 'production',
      sameSite: 'lax',
      path: '/',
      maxAge: 60 * 15,
    });

    response.setCookie('refreshToken', tokens.refreshToken, {
      httpOnly: true,
      secure: process.env.NODE_ENV === 'production',
      sameSite: 'lax',
      path: '/',
      maxAge: 60 * 60 * 24 * 7,
    });

    const { accessToken, refreshToken } = tokens;
    response.send({
      message: 'Login successful',
      tokens: {
        accessToken,
        refreshToken,
      },
      user: tokens.user,
    });
  }

  // generate and return csrf token for frontend to use in subsequent requests
  @HttpCode(HttpStatus.OK)
  @Get('/csrf/token')
  async getToken(@Req() req: FastifyRequest) {
    return {
      csrfToken: (req as any).csrfToken(),
    };
  }
  @Permissions('user:*')
  @UseGuards(TenantGuard, RolesGuard, PermissionsGuard)
  @Roles('ADMIN')
  @Get('/users')
  getUsers(@Req() req: FastifyRequest) {
    return 'hello';
  }
}
