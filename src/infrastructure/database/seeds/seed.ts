import { DrizzleService } from '../drizzle.service';
import { seedPlatformOwner } from './platform-owner.seed';
import { seedRoles } from './roles.seed';
import { seedPlatformTenant } from './tenants.seed';

// seed.ts
export async function seedMainFunction(db: DrizzleService) {
  const tenant = await seedPlatformTenant(db);
  await seedRoles(db, tenant);
  //  await seedPermissions(db);
  // await seedRolePermissions(db);
  await seedPlatformOwner(db, tenant);
  console.log('database seeded');
}
