import { Injectable } from '@nestjs/common';
import { RegisterUserUseCase } from '../use-cases/register-user.usecase';
import { LoginUserUseCase } from '../use-cases/login.usecase';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RoleUseCase } from '../use-cases/role.usecase';
import { RoleDto } from '../../../common/dto/role.dto';
import { AssignPermissionsToRoleUseCase } from '../use-cases/assign-permissions-to-role.usecase';
import { AssignPermissionsDto } from '../../../common/dto/assign.permissions.dto';
import { Trace } from '../../../common/decorators/trace.decorator';
import { BaseService } from '../../../shared/base/base.service';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { UserUseCase } from '../use-cases/user.usecase';
import { RefreshTokenUseCase } from '../use-cases/refresh-token.usecase';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';

@Injectable()
export class AuthService extends BaseService {
  constructor(
    readonly assignPermissionsToRoleUseCase: AssignPermissionsToRoleUseCase,
    readonly registerUseCase: RegisterUserUseCase,
    readonly loginUseCase: LoginUserUseCase,
    readonly roleUseCase: RoleUseCase,
    readonly logger: LoggerService,
    readonly redis: RedisService,
    readonly userUseCase: UserUseCase,
    readonly refreshTokenUseCase: RefreshTokenUseCase,
    readonly requestContext: RequestContextService,
  ) {
    super(registerUseCase, loginUseCase, logger);
  }

  @Trace('AuthService.refreshToken')
  async refreshToken(token: string) {
    return await this.refreshTokenUseCase.execute(token);
  }
  @Trace('AuthService.getCurrentUser')
  async getCurrentUser() {
    const currentUser = await this.userUseCase.getCurrentUser();
    if (!currentUser) {
      throw new Error('No user found in the current context');
    }
    return currentUser;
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
  async logout() {
    const ctx = this.requestContext.getStore();
    const sessionId = ctx?.sessionId;
    if (!sessionId) return;
    
    const userId = ctx?.userId;

    await this.redis.delete(`${REDIS_KEYS.USER_SESSION}:${sessionId}`);
    await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}`);
    await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}:previous`);
    
    if (userId) {
      await this.redis.getClient().sRem(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`, sessionId);
    }
  }

  @Trace('AuthService.getUserSessions')
  async getUserSessions() {
    const userId = this.requestContext.getStore()?.userId;
    if (!userId) return [];

    const currentSessionId = this.requestContext.getStore()?.sessionId;
    const sessionIds = await this.redis.getClient().sMembers(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`);
    
    const sessions: any[] = [];
    for (const sid of sessionIds) {
      const sessionStr = await this.redis.get(`${REDIS_KEYS.USER_SESSION}:${sid}`);
      if (sessionStr) {
        sessions.push({
          ...(typeof sessionStr === 'string' ? JSON.parse(sessionStr) : sessionStr),
          isCurrent: sid === currentSessionId
        });
      } else {
        // Cleanup stale session IDs from the set
        await this.redis.getClient().sRem(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`, sid);
      }
    }
    
    // Sort so the current session is at the top
    return sessions.sort((a, b) => {
      if (a.isCurrent) return -1;
      if (b.isCurrent) return 1;
      return new Date(b.lastActiveAt).getTime() - new Date(a.lastActiveAt).getTime();
    });
  }

  @Trace('AuthService.revokeSession')
  async revokeSession(targetSessionId: string) {
    const userId = this.requestContext.getStore()?.userId;
    if (!userId) return false;

    // Ensure the session belongs to the user
    const isMember = await this.redis.getClient().sIsMember(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`, targetSessionId);
    if (!isMember) return false;

    await this.redis.delete(`${REDIS_KEYS.USER_SESSION}:${targetSessionId}`);
    await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${targetSessionId}`);
    await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${targetSessionId}:previous`);
    await this.redis.getClient().sRem(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`, targetSessionId);
    return true;
  }

  @Trace('AuthService.revokeAllOtherSessions')
  async revokeAllOtherSessions() {
    const userId = this.requestContext.getStore()?.userId;
    const currentSessionId = this.requestContext.getStore()?.sessionId;
    if (!userId || !currentSessionId) return;

    const sessionIds = await this.redis.getClient().sMembers(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`);
    
    for (const sid of sessionIds) {
      if (sid !== currentSessionId) {
        await this.redis.delete(`${REDIS_KEYS.USER_SESSION}:${sid}`);
        await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${sid}`);
        await this.redis.delete(`${REDIS_KEYS.REFRESH_TOKEN}:${sid}:previous`);
        await this.redis.getClient().sRem(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`, sid);
      }
    }
  }
}
