import { pgTable, uuid, varchar, timestamp, integer, jsonb, text } from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm/relations';
import { farmerMlProfiles } from '../farmersML/farmer-ml-profiles.schema';
import { real } from 'drizzle-orm/pg-core';
import { users } from './user.schema';
import { regions } from '../regions/regions';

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
  regionId: uuid('region_id').references(() => regions.id),
  latitude: real('latitude'),
  longitude: real('longitude'),
  profilePicture: varchar('profile_picture', {
    length: 255,
  }),
  
  // Identity
  nin: varchar('nin', { length: 50 }),
  gender: varchar('gender', { length: 20 }),
  dateOfBirth: timestamp('date_of_birth'),
  
  // Household
  householdSize: integer('household_size'),
  dependents: integer('dependents'),
  educationLevel: varchar('education_level', { length: 100 }),
  
  // Farm
  landTenure: varchar('land_tenure', { length: 100 }),
  farmPhoto: varchar('farm_photo', { length: 255 }),
  crops: jsonb('crops'),
  
  // Vulnerability
  incomeBand: varchar('income_band', { length: 100 }),
  shocksExperienced: jsonb('shocks_experienced'),
  supportReceived: varchar('support_received', { length: 255 }),
  marketAccess: varchar('market_access', { length: 255 }),
  distanceToMarket: real('distance_to_market'),
  vulnerabilityScore: real('vulnerability_score'),
  
  // Verification / Review
  verificationStatus: varchar('verification_status', { length: 50 }).default('PENDING').notNull(),
  rejectionReason: text('rejection_reason'),
  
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
  region: one(regions, {
    fields: [farmersProfiles.regionId],
    references: [regions.id],
  }),
}));
