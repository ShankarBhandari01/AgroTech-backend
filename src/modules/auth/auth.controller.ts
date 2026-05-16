import {
  Body,
  Controller,
  Get,
  Post,
  Req,
  Res,
  UseGuards,
} from '@nestjs/common';

import type { FastifyReply } from 'fastify';

import { LoginDto } from '../../common/dto/login.dto';
import { AuthService } from './auth.service';
import { Roles, Public } from '../../common/decorators/roles.decorator';
import { RolesGuard } from '../../common/guards/roles.guard';
import { TenantGuard } from '../../common/guards/tanant.guard';
import { RegisterDto } from '../../common/dto/register.dto';

@Controller('/auth')
export class AuthController {
  constructor(private readonly authService: AuthService) {}

  @Public()
  @Post('/register-tenant')
  async register(
    @Body() dto: RegisterDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const user = await this.authService.register(dto);

    return {
      message: 'Registration successful',
      user,
    };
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

    return {
      message: 'Login successful',
      tokens
    };
  }

  @Roles('ADMIN')
  @UseGuards(TenantGuard, RolesGuard)
  @Get('/users')
  getUsers(@Req() req: any) {
    return 'hello';
    // return this.usersService.findAllByTenant(req.user.tenantId);
  }
}
