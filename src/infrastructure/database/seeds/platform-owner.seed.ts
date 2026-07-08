// platform-owner.seed.ts

import { RoleEnum } from '../../../common/enums/role.enum';
import { DrizzleService } from '../drizzle.service';
import { userRoles } from '../schemas/roles/user.roles';
import { officeUserProfiles } from '../schemas/users/office-user-profiles';
import { users } from '../schemas/users/user.schema';
import { tenants } from '../schemas/tenants/tenant.schema';
import { eq } from 'drizzle-orm';
import * as bcrypt from 'bcrypt';

export async function seedPlatformOwner(database: DrizzleService, tenant: any) {
  const existing = await database.db.query.users.findFirst({
    where: (u, { eq }) => eq(u.email, process.env.PLATFORM_ADMIN_EMAIL!),
  });

  if (existing) {
    return;
  }

  const passwordHash = await bcrypt.hash(
    process.env.PLATFORM_ADMIN_PASSWORD!,
    12,
  );

  const [user] = await database.db
    .insert(users)
    .values({
      tenantId: tenant.id,
      firstName: 'Platform',
      lastName: 'Administrator',
      email: process.env.PLATFORM_ADMIN_EMAIL!,
      phone: process.env.PLATFORM_ADMIN_PHONE!,
      passwordHash,
    })
    .returning();

  const superAdmin = await database.db.query.roles.findFirst({
    where: (r, { eq }) => eq(r.name, RoleEnum.SUPER_ADMIN),
  });

  await database.db.insert(userRoles).values({
    userId: user.id,
    roleId: superAdmin!.id,
  });

  await database.db.insert(officeUserProfiles).values({
    userId: user.id,
    employeeCode: 'SYS-001',
    jobTitle: 'Platform Administrator',
  });
}
