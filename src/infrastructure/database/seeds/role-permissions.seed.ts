import { RoleEnum } from '../../../common/enums/role.enum';
import { PermissionEnum } from '../../../common/enums/permission.enum';
import { DrizzleService } from '../drizzle.service';
import { roles } from '../schemas/roles/role.schema';
import { permissions } from '../schemas/roles/permissions.schema';
import { rolePermissions } from '../schemas/roles/role.permission.schema';
import { eq, inArray } from 'drizzle-orm';

export async function seedRolePermissions(database: DrizzleService, tenant: any) {
  // Fetch all roles and permissions
  const allRoles = await database.db.select().from(roles).where(eq(roles.tenantId, tenant.id));
  const allPermissions = await database.db.select().from(permissions);

  const getRoleId = (name: string) => allRoles.find((r) => r.name === name)?.id;
  const getPermissionId = (name: string) => allPermissions.find((p) => p.name === name)?.id;

  const rolePermissionMap: Record<string, string[]> = {
    [RoleEnum.SUPER_ADMIN]: Object.values(PermissionEnum),
    [RoleEnum.ADMIN]: [
      PermissionEnum.USERS_MANAGE,
      PermissionEnum.USERS_READ,
      PermissionEnum.FARMERS_REVIEW,
      PermissionEnum.FARMERS_MANAGE,
      PermissionEnum.FARMERS_READ,
      PermissionEnum.SETTINGS_MANAGE,
      PermissionEnum.SETTINGS_READ,
      PermissionEnum.ROLES_MANAGE,
      PermissionEnum.ROLES_READ,
    ],
    [RoleEnum.FARMER]: [],
    [RoleEnum.EXTENSION_WORKER]: [
      PermissionEnum.FARMERS_MANAGE,
      PermissionEnum.FARMERS_READ,
    ],
    [RoleEnum.OFFICE_USER]: [
      PermissionEnum.FARMERS_READ,
      PermissionEnum.USERS_READ,
    ],
    [RoleEnum.OWNER]: Object.values(PermissionEnum),
  };

  const inserts: { roleId: string; permissionId: string }[] = [];

  for (const [roleName, permissionNames] of Object.entries(rolePermissionMap)) {
    const roleId = getRoleId(roleName);
    if (!roleId) continue;

    for (const permName of permissionNames) {
      const permissionId = getPermissionId(permName);
      if (permissionId) {
        inserts.push({ roleId, permissionId });
      }
    }
  }

  if (inserts.length > 0) {
    await database.db
      .insert(rolePermissions)
      .values(inserts)
      .onConflictDoNothing();
  }
}
