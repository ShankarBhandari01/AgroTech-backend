import { Role } from '../../../common/types/role.type';

export type AuthUser = {
  userId: string;
  role: Role;
  permissions?: string[];
  tenantId: string;
};
