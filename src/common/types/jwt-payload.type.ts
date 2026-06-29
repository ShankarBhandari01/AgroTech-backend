import { Role } from './role.type';

export type JwtPayload = {
  sub: string;
  tenantId: string;
  role: string;
  permissions: string[];
};
