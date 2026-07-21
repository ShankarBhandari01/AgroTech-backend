import { DrizzleService } from '../drizzle.service';
import { seedPlatformOwner } from './platform-owner.seed';
import { seedRoles } from './roles.seed';
import { seedPlatformTenant } from './tenants.seed';

import { seedPermissions } from './permissions.seed';
import { seedRolePermissions } from './role-permissions.seed';

// seed.ts
export async function seedMainFunction(db: DrizzleService) {
  const tenant = await seedPlatformTenant(db);
  await seedRoles(db, tenant);
  await seedPermissions(db);
  await seedRolePermissions(db, tenant);
  await seedPlatformOwner(db, tenant);
  console.log('database seeded');
}
