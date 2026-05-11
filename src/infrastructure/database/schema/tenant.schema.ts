import { pgTable, uuid, varchar, timestamp, pgEnum } from 'drizzle-orm/pg-core';

export const tenantStatusEnum = pgEnum('tenant_status', [
  'ACTIVE',
  'SUSPENDED',
  'DELETED',
]);

export const tenants = pgTable('tenants', {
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
});
