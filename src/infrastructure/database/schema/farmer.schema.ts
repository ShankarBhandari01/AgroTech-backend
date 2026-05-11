import { pgTable, uuid, varchar, timestamp, pgEnum } from 'drizzle-orm/pg-core';
import { tenants } from './tenant.schema';

export const farmers = pgTable('farmers', {
  id: uuid('id').defaultRandom().primaryKey(),

  tenantId: uuid('tenant_id')
    .references(() => tenants.id)
    .notNull(),

  fullName: varchar('full_name', { length: 255 }).notNull(),

  phone: varchar('phone', { length: 20 }),

  location: varchar('location', { length: 255 }),

  farmSize: varchar('farm_size', { length: 50 }),

  createdAt: timestamp('created_at').defaultNow().notNull(),
});
