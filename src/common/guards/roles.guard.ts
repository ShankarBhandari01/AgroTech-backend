import { CanActivate, ExecutionContext, Injectable } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { roles } from '../../infrastructure/database/schemas/roles/role.schema';
import { RoleEnum } from '../enums/role.enum';
import { boolean } from 'drizzle-orm/gel-core';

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
    const userRoles = new Set(user.roles.map((r: any) => r.role.name));
    if (userRoles.has(RoleEnum.SUPER_ADMIN)) {
      return true;
    }
    return requiredRoles.some((role) => userRoles.has(role));
  }
}
