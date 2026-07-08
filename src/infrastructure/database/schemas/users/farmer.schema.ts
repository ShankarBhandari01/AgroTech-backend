import { pgTable, uuid, varchar, timestamp } from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm/relations';
import { farmerMlProfiles } from '../farmersML/farmer-ml-profiles.schema';
import { real } from 'drizzle-orm/pg-core';
import { users } from './user.schema';

export const farmersProfiles = pgTable('farmer_profiles', {
  userId: uuid('user_id')
    .primaryKey()
    .references(() => users.id, {
      onDelete: 'cascade',
    }),

  farmSize: varchar('farm_size', { length: 50 }),
  location: varchar('location', { length: 255 }),
  state: varchar('state', { length: 100 }),
  lga: varchar('lga', { length: 100 }),
  latitude: real('latitude'),
  longitude: real('longitude'),
  profilePicture: varchar('profile_picture', {
    length: 255,
  }),
  status: varchar('status', {
    length: 50,
  }).default('active'),

  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const farmersRelations = relations(farmersProfiles, ({ one }) => ({
  user: one(users, {
    fields: [farmersProfiles.userId],
    references: [users.id],
  }),
  mlProfile: one(farmerMlProfiles, {
    fields: [farmersProfiles.userId],
    references: [farmerMlProfiles.farmerId],
  }),
}));
