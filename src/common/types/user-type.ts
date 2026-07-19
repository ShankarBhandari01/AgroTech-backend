import { Role } from './role.type';
export interface User {
  id: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  address: string;

  createdAt: string;
  updatedAt: string;

  passwordHash: string;

  roleId: string;
  tenantId: string;

  roles: UserRolesList[];
  tenant: any;
}

export interface UserRolesList {
  userId: string;
  roleId: string;
  createdAt: string;
  role: Role;
}