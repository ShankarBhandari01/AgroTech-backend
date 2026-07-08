// tenants.seed.ts

import { DrizzleService } from '../drizzle.service';
import { tenants } from '../schemas/tenants/tenant.schema';

export async function seedPlatformTenant(database: DrizzleService) {
  const existing = await database.db.query.tenants.findFirst({
    where: (tenant, { eq }) => eq(tenant.slug, 'farmerxential-org'),
  });

  if (existing) {
    return existing;
  }
  const [tenant] = await database.db
    .insert(tenants)
    .values({
      name: 'Platform',
      slug: 'farmerxential-org',
      status: 'ACTIVE',
      type: 'PLATFORM',
    })
    .onConflictDoNothing()
    .returning();

  return tenant;
}
