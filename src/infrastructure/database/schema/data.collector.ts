import { pgTable, uuid, varchar, timestamp, index } from 'drizzle-orm/pg-core';
import { roles } from './role.schema';

export const dataCollectorScheme = pgTable(
  'data_collectors',
  {
    id: uuid('id').defaultRandom().primaryKey(),

    firstName: varchar('first_name', { length: 255 }).notNull(),
    lastName: varchar('last_name', { length: 255 }).notNull(),

    email: varchar('email', { length: 255 }).notNull().unique(),
    phone: varchar('phone', { length: 20 }).notNull().unique(),

    address: varchar('address', { length: 255 }),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),

    roleId: uuid('role_id')
      .notNull()
      .references(() => roles.id),
  },
  (table) => [
    index('data_collector_email_idx').on(table.email),
    index('data_collector_phone_idx').on(table.phone),
  ],
);
