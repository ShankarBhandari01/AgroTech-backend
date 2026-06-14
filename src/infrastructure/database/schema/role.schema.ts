import { pgTable, uuid, varchar, timestamp, pgEnum } from 'drizzle-orm/pg-core';
import { tenants } from './tenant.schema';
export const rolePgEnum = pgEnum('role', [
  'ADMIN',
  'SUPER_ADMIN',
  'GUEST',
  'FARMER',
  'OWNER',
  'MANAGER',
  'WORKER',
  'SUPERVISOR',
  'CONSULTANT',
  'ANALYST',
  'DEVELOPER',
  'DESIGNER',
  'MARKETER',
  'SALES',
  'SUPPORT',
  'HR',
  'FINANCE',
  'LEGAL',
]);

export const roles = pgTable('roles', {
  id: uuid('id').defaultRandom().primaryKey(),

  tenantId: uuid('tenant_id')
    .references(() => tenants.id, {
      onDelete: 'cascade',
    })
    .notNull(),
  name: varchar('name', { length: 100 }).notNull().unique(),
  description: varchar('description', { length: 255 }),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});
