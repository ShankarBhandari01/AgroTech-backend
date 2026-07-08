import {
  pgTable,
  uuid,
  varchar,
  timestamp,
  pgEnum,
  index,
} from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';
import { users } from '../users/user.schema';


export const tenantStatusEnum = pgEnum('tenant_status', [
  'ACTIVE',
  'SUSPENDED',
  'DELETED',
]);

export const tenantTypeEnum = pgEnum('tenant_type', [
  'PLATFORM',
  'GOVERNMENT',
  'NGO',
  'COMPANY',
  'COOPERATIVE',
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

    type: tenantTypeEnum('type').default('COMPANY').notNull(),
    status: tenantStatusEnum('status').default('ACTIVE').notNull(),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [index('idx_tenants_name').on(table.name)],
);

// manay tenants has many users
export const tenantsRelations = relations(tenants, ({ many }) => ({
  users: many(users),
}));
