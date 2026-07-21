import { CanActivate, ExecutionContext, Injectable } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { RoleEnum } from '../enums/role.enum';

@Injectable()
export class RolesGuard implements CanActivate {
  constructor(private readonly reflector: Reflector) {}

  canActivate(context: ExecutionContext): boolean {
    const requiredRoles =
      this.reflector.get<string[]>('roles', context.getHandler()) ?? [];
    if (requiredRoles.length === 0) {
      return true;
    }
    const { user } = context.switchToHttp().getRequest();
    // Prefer lightweight role names from the token; fall back to the roles tree
    // rehydrated from the session.
    const roleNames: string[] =
      user.roleNames?.length
        ? user.roleNames
        : (user.roles || []).map((r: any) => r.role?.name).filter(Boolean);
    const userRoles = new Set(roleNames);
    if (userRoles.has(RoleEnum.SUPER_ADMIN)) {
      return true;
    }
    return requiredRoles.some((role) => userRoles.has(role));
  }
}
