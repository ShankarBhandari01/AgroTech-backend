import { Injectable, CanActivate, ExecutionContext } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { RequestContextService } from '../request-context/request-context.service';

@Injectable()
export class PermissionsGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly context: RequestContextService,
  ) {}

  canActivate(context: ExecutionContext): boolean {
    const required = this.reflector.getAllAndOverride<string[]>('permissions', [
      context.getHandler(),
      context.getClass(),
    ]);

    if (!required?.length) return true;

    const userPermissions = this.context.getStore().permissions ?? [];


    if (userPermissions.includes('*:*')) {
      return true;
    }

    return required.some((requiredPerm) => {
      if (requiredPerm.endsWith(':*')) {
        const prefix = requiredPerm.split(':')[0];
        return userPermissions.some((p) => p.startsWith(prefix));
      }

      return userPermissions.includes(requiredPerm);
    });
  }
}
