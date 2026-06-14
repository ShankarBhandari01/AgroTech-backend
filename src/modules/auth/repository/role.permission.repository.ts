export abstract class RolePermissionRepository {
  abstract assignPermissions(
    roleId: string,
    permissionIds: string[],
  ): Promise<void>;

  abstract removePermissions(
    roleId: string,
    permissionIds: string[],
  ): Promise<void>;

  abstract getPermissions(roleId: string): Promise<string[]>;
}
