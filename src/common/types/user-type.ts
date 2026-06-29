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

  role: Role;
  tenant: any;
}
