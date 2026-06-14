import { pgTable, uuid, varchar, timestamp, index } from 'drizzle-orm/pg-core';
import { tenants } from './tenant.schema';
import { roles } from './role.schema';

export const users = pgTable(
  'users',
  {
    id: uuid('id').defaultRandom().primaryKey(),

    email: varchar('email', {
      length: 255,
    })
      .notNull()
      .unique(),

    passwordHash: varchar('password_hash', {
      length: 255,
    }).notNull(),

    roleId: uuid('role_id')
      .notNull()
      .references(() => roles.id),

    tenantId: uuid('tenant_id')
      .notNull()
      .references(() => tenants.id, {
        onDelete: 'cascade',
      }),

    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (table) => [
    index('idx_users_email').on(table.email),
    index('idx_users_role_id').on(table.roleId),
    index('idx_users_tenant_id').on(table.tenantId),
  ],
);
