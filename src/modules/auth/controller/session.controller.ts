import {
  Controller,
  Get,
  Delete,
  Param,
  HttpStatus,
  HttpCode,
  UseGuards,
} from '@nestjs/common';
import { SessionService } from '../service/session.service';
import { JwtAuthGuard } from '../../../common/guards/auth.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';

@UseGuards(JwtAuthGuard, RolesGuard)
@Controller('/admin-dashboard')
export class SessionController {
  constructor(private readonly sessionService: SessionService) {}

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/sessions')
  @HttpCode(HttpStatus.OK)
  async getActiveSessions() {
    const sessions = await this.sessionService.getActiveSessions();
    return {
      message: 'Active sessions retrieved successfully.',
      data: sessions,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Delete('/sessions/:userId')
  @HttpCode(HttpStatus.OK)
  async revokeSession(@Param('userId') userId: string) {
    await this.sessionService.revokeSession(userId);
    return {
      message: 'Session revoked successfully.',
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/online')
  @HttpCode(HttpStatus.OK)
  async getOnlineUsers() {
    const users = await this.sessionService.getOnlineUsers();
    return {
      message: 'Online users retrieved successfully.',
      data: users,
    };
  }
}
