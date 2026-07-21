import { PermissionEnum } from '../../../common/enums/permission.enum';
import { DrizzleService } from '../drizzle.service';
import { permissions } from '../schemas/roles/permissions.schema';

export async function seedPermissions(database: DrizzleService) {
  for (const name of Object.values(PermissionEnum)) {
    await database.db
      .insert(permissions)
      .values({
        name,
        description: `Permission for ${name}`,
      })
      .onConflictDoNothing();
  }
}
