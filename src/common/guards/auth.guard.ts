import {
  Injectable,
  ExecutionContext,
  UnauthorizedException,
} from '@nestjs/common';
import { AuthGuard } from '@nestjs/passport';
import { Reflector } from '@nestjs/core';
import { RequestContextService } from '../../common/request-context/request-context.service';
@Injectable()
export class JwtAuthGuard extends AuthGuard('jwt') {
  constructor(
    private readonly reflector: Reflector,
    private readonly context: RequestContextService,
  ) {
    super();
  }

  canActivate(context: ExecutionContext) {
    const isPublic = this.reflector.getAllAndOverride<boolean>('isPublic', [
      context.getHandler(),
      context.getClass(),
    ]);

    if (isPublic) return true;

    return super.canActivate(context);
  }

  handleRequest(err: unknown, user: any, info: any) {
    if (err || !user) {
      throw new UnauthorizedException(info?.message || 'Unauthorized');
    }
    const store = this.context.getStore();

    if (!store) {
      return false;
    }
    Object.assign(store, {
      userId: user.userId,
      tenantId: user.tenantId,
      sessionId: user.sessionId,
      roleName: user.roleNames,
      // Permissions are resolved from the roles tree rehydrated from the
      // session (the JWT itself no longer carries them).
      permissions: (user.roles || [])
        .flatMap((r: any) => r.role?.rolePermissions || [])
        .map((rp: any) => rp.permission?.name)
        .filter(Boolean),
    });
    return user;
  }
}
