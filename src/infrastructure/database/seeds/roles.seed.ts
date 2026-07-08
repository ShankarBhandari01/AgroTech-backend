// roles.seed.ts
import { RoleEnum } from '../../../common/enums/role.enum';
import { DrizzleService } from '../drizzle.service';
import { roles } from '../schemas/roles/role.schema';

export async function seedRoles(database: DrizzleService, tenant: any) {
  for (const name of Object.values(RoleEnum)) {
    await database.db
      .insert(roles)
      .values({
        name,
        tenantId: tenant.id,
        description:"This is platfrom owners"
      })
      .onConflictDoNothing();
  }
}
