import { SetMetadata } from '@nestjs/common';

export const Roles = (...roles: readonly string[]): MethodDecorator =>
  SetMetadata('roles', roles);

export const Public = () => SetMetadata('isPublic', true);