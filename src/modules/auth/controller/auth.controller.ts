import {
  Body,
  Controller,
  Get,
  Post,
  Delete,
  Req,
  Param,
  Res,
  UseGuards,
  HttpStatus,
  HttpCode,
} from '@nestjs/common';

import type { FastifyReply, FastifyRequest } from 'fastify';

import { LoginDto } from '../../../common/dto/login.dto';
import { AuthService } from '../service/auth.service';
import { Roles, Public } from '../../../common/decorators/roles.decorator';
import { Permissions } from '../../../common/decorators/permissions.decorator';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { TenantGuard } from '../../../common/guards/tanant.guard';
import { RegisterDto } from '../../../common/dto/register.dto';
import { RoleDto } from '../../../common/dto/role.dto';
import { PermissionDto } from '../../../common/dto/permission.dto';
import { AssignPermissionsDto } from '../../../common/dto/assign.permissions.dto';
import { PermissionsGuard } from '../../../common/guards/permissions.guard';
import { RoleEnum } from '../../../common/enums/role.enum';
import { Permission } from '../../../shared/constants/permissions.constants';
import { logout, assignAuthCookies } from '../../../common/utils/cookies.util';
import { createResponse } from '../../../common/utils/api-response-helper';

@Controller('/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Get('/me')
  @HttpCode(HttpStatus.OK)
  async getMe(@Res({ passthrough: true }) response: FastifyReply) {
    const user = await this.authService.getCurrentUser();
    response.send({
      message: 'Current user fetched successfully',
      user,
    });
  }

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

  @Roles(RoleEnum.ADMIN)
  @Permissions(Permission.USER_READ)
  @UseGuards(TenantGuard, RolesGuard, PermissionsGuard)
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
  // this register is for tenants user
  @Public()
  @Post('/register-tenant-user')
  @HttpCode(HttpStatus.CREATED)
  async register(@Body() dto: RegisterDto<any>) {
    const user = await this.authService.register(dto);
    return createResponse(user, 'Registration successful');
  }

  @Public()
  @Post('/login')
  @HttpCode(HttpStatus.OK)
  @UseGuards(TenantGuard)
  async login(
    @Req() request: FastifyRequest,
    @Body() dto: LoginDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const userAgent = request.headers['user-agent'] || 'Unknown Device';
    const ipAddress = request.ip || request.headers['x-forwarded-for'] || 'Unknown IP';
    
    const userloginRes = await this.authService.login(dto, { userAgent, ipAddress: ipAddress as string });
    const { accessToken, refreshToken } = userloginRes;

    assignAuthCookies(response, { refreshToken }, dto.remember);

    response.send({
      message: 'Login successful',
      tokens: {
        accessToken,
      },
    });
  }

  @Post('/logout')
  @HttpCode(HttpStatus.OK)
  async logout(
    @Req() request: FastifyRequest,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    await this.authService.logout();
    logout(request, response);
    response.send({
      message: 'Logout successful',
    });
  }

  @Get('/sessions')
  @HttpCode(HttpStatus.OK)
  async getSessions() {
    const sessions = await this.authService.getUserSessions();
    return {
      message: 'Active sessions retrieved successfully.',
      data: sessions,
    };
  }

  @Delete('/sessions/:id')
  @HttpCode(HttpStatus.OK)
  async revokeSession(@Param('id') id: string) {
    const success = await this.authService.revokeSession(id);
    if (!success) {
      return { message: 'Session not found or could not be revoked.' };
    }
    return { message: 'Session revoked successfully.' };
  }

  @Delete('/sessions')
  @HttpCode(HttpStatus.OK)
  async revokeAllOtherSessions() {
    await this.authService.revokeAllOtherSessions();
    return { message: 'All other sessions revoked successfully.' };
  }

  @Public()
  @Post('/refresh')
  @HttpCode(HttpStatus.OK)
  async refresh(
    @Req() request: FastifyRequest,
    @Body() body: { refreshToken?: string },
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const token = body.refreshToken || (request as any).cookies?.['refreshToken'];
    if (!token) {
      return response.status(HttpStatus.UNAUTHORIZED).send({ message: 'Refresh token is required' });
    }

    const tokens = await this.authService.refreshToken(token);

    assignAuthCookies(response, { refreshToken: tokens.refreshToken }, true); // Keep it persistent if it was

    response.send({
      message: 'Token refreshed successfully',
      tokens: {
        accessToken: tokens.accessToken,
      },
    });
  }

  @HttpCode(HttpStatus.OK)
  @Get('/csrf/token')
  async getToken(@Req() req: FastifyRequest) {
    return {
      csrfToken: (req as any).csrfToken(),
    };
  }

  @Permissions(Permission.USER_READ)
  @UseGuards(TenantGuard, RolesGuard, PermissionsGuard)
  @Roles(RoleEnum.ADMIN)
  @Get('/users')
  getUsers(@Req() req: FastifyRequest) {
    return 'hello';
  }
}
