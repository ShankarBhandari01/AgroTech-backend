import {
  pgTable,
  uuid,
  varchar,
  timestamp,
  pgEnum,
  index,
} from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';

import { users } from './user.schema';

export const tenantStatusEnum = pgEnum('tenant_status', [
  'ACTIVE',
  'SUSPENDED',
  'DELETED',
]);

export const tenants = pgTable(
  'tenants',
  {
    id: uuid('id').defaultRandom().primaryKey(),

    name: varchar('name', {
      length: 255,
    }).notNull(),

    slug: varchar('slug', {
      length: 255,
    })
      .notNull()
      .unique(),

    status: tenantStatusEnum('status').default('ACTIVE').notNull(),

    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (table) => [
    index('idx_tenants_name').on(table.name),
    index('idx_tenants_slug').on(table.slug),
  ],
);

// manay tenants has many users
export const tenantsRelations = relations(tenants, ({ many }) => ({
  users: many(users),
}));
