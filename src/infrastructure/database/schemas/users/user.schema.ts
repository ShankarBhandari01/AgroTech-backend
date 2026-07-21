import {
  pgTable,
  uuid,
  varchar,
  timestamp,
  index,
  uniqueIndex,
} from 'drizzle-orm/pg-core';
import { tenants } from '../tenants/tenant.schema';
import { relations } from 'drizzle-orm';
import { officeUserProfiles } from './office-user-profiles';
import { farmersProfiles } from './farmer.schema';
import { extensionWorkerProfiles } from './extension-worker-profiles';
import { userRoles } from '../roles/user.roles';

// this schema is the top level, single point of authentication.
export const users = pgTable(
  'users',
  {
    id: uuid('id').defaultRandom().primaryKey(),

    tenantId: uuid('tenant_id')
      .notNull()
      .references(() => tenants.id, {
        onDelete: 'cascade',
      }),

    firstName: varchar('first_name', { length: 255 }).notNull(),
    lastName: varchar('last_name', { length: 255 }).notNull(),

    email: varchar('email', { length: 255 }),
    phone: varchar('phone', { length: 20 }).notNull(),

    address: varchar('address', { length: 255 }),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),

    passwordHash: varchar('password_hash', {
      length: 255,
    }).notNull(),

    status: varchar('status', { length: 20 }).notNull().default('active'),
    createdBy: uuid('created_by'),
  },
  (table) => [
    // same email and phone allowed in different tenants
    uniqueIndex('users_tenant_email_unique').on(table.tenantId, table.email),
    uniqueIndex('users_tenant_phone_unique').on(table.tenantId, table.phone),

    index('idx_users_email').on(table.email),
    index('idx_users_tenant_id').on(table.tenantId),
  ],
);

export const usersRelations = relations(users, ({ one, many }) => ({
  tenant: one(tenants, {
    fields: [users.tenantId],
    references: [tenants.id],
  }),

  roles: many(userRoles),
  officeProfile: one(officeUserProfiles),
  farmer: one(farmersProfiles),
  extensionWorker: one(extensionWorkerProfiles),
}));
