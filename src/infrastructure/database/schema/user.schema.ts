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

export const users = pgTable('users', {
  id: uuid('id').defaultRandom().primaryKey(),

  email: varchar('email', {
    length: 255,
  })
    .notNull()
    .unique(),

  passwordHash: varchar('password_hash', {
    length: 255,
  }).notNull(),

  role: rolePgEnum('role').default('GUEST'),

  tenantId: uuid('tenant_id')
    .notNull()
    .references(() => tenants.id, {
      onDelete: 'cascade',
    }),

  createdAt: timestamp('created_at').defaultNow().notNull(),
});
