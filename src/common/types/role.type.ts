import { type PermissionDTO } from '../dto/permission.dto';

export interface Role {
  id: string;
  name: string;
  description: string;
  tenantId: string;
  rolePermissions: PermissionDTO[];
}
