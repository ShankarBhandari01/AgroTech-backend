import { UserRolesList } from './user-type';

export type JwtPayload = {
  sub: string;
  tenantId: string;
  roles: UserRolesList[];
};
