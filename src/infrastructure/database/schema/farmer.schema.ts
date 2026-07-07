import { pgTable, uuid, varchar, timestamp } from 'drizzle-orm/pg-core';
import { tenants } from './tenant.schema';
import { relations } from 'drizzle-orm/relations';
import { farmerMlProfiles } from './farmer-ml-profiles.schema';
import { real } from 'drizzle-orm/pg-core';
export const farmers = pgTable('farmers', {
  id: uuid('id').defaultRandom().primaryKey(),

  tenantId: uuid('tenant_id')
    .references(() => tenants.id)
    .notNull(),

  firstName: varchar('first_name', { length: 255 }).notNull(),
  lastName: varchar('last_name', { length: 255 }).notNull(),

  phone: varchar('phone', { length: 20 }),

  location: varchar('location', { length: 255 }),

  farmSize: varchar('farm_size', { length: 50 }),
  state: varchar('state', { length: 100 }),
  lga: varchar('lga', { length: 100 }),
  status: varchar('status', { length: 50 }).default('active').notNull(),
  latitude: real('latitude'),
  longitude: real('longitude'),
  profilePicture: varchar('profile_picture', { length: 255 }),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});

export const farmersRelations = relations(farmers, ({ one }) => ({
  tenant: one(tenants, {
    fields: [farmers.tenantId],
    references: [tenants.id],
  }),
  mlProfile: one(farmerMlProfiles, {
    fields: [farmers.id],
    references: [farmerMlProfiles.farmerId],
  }),
}));
