import { CanActivate, ExecutionContext, Injectable } from '@nestjs/common';

import { Reflector } from '@nestjs/core';
import { RequestContextService } from '../../infrastructure/context/request-context.service';

@Injectable()
export class RolesGuard implements CanActivate {
  constructor(
    private readonly reflector: Reflector,
    private readonly context: RequestContextService,
  ) {}

  canActivate(context: ExecutionContext): boolean {
    const roles = this.reflector.get<string[]>('roles', context.getHandler());

    if (!roles || roles.length === 0) return true;

    const user = this.context.getUser();

    if (user) {
      const assignRoleName = user.role.name;
      return roles.includes(assignRoleName);
    } else {
      return false;
    }
  }
}
