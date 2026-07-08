import {
  pgTable,
  uuid,
  integer,
  real,
  boolean,
  timestamp,
  jsonb,
} from 'drizzle-orm/pg-core';

import { farmersProfiles } from '../users/farmer.schema';
import { relations } from 'drizzle-orm';

export const farmerMlProfiles = pgTable('farmers_ml_profiles', {
  id: uuid('id').defaultRandom().primaryKey(),

  farmerId: uuid('farmer_id')
    .references(() => farmersProfiles.userId, {
      onDelete: 'cascade',
    })
    .notNull()
    .unique(),

  /**
   * Household Features
   */

  householdSize: integer('household_size').default(0).notNull(),
  householdMaxEducation: integer('household_max_education')
    .default(0)
    .notNull(),

  headGender: integer('head_gender').default(0).notNull(),
  dependencyRatio: real('dependency_ratio').default(0).notNull(),

  /**
   * Farm Practice Features
   */

  farmingExperienceYears: integer('farming_experience_years')
    .default(0)
    .notNull(),
  hasExtensionAccess: boolean('has_extension_access').default(false).notNull(),
  receivedAssistance: boolean('received_assistance').default(false).notNull(),
  usedFertilizer: boolean('used_fertilizer').default(false).notNull(),
  receivedCredit: boolean('received_credit').default(false).notNull(),
  hasVeterinaryAccess: boolean('has_veterinary_access')
    .default(false)
    .notNull(),

  /**
   * Economic Features
   */
  assetScore: real('asset_score').default(0).notNull(),
  digitalAccessScore: real('digital_access_score').default(0).notNull(),
  marketAccessScore: real('market_access_score').default(0).notNull(),
  transportCost: real('transport_cost').default(0).notNull(),

  /**
   * Agriculture History
   */

  yieldValue: real('yield_value').default(0).notNull(),
  postharvestActivityScore: real('postharvest_activity_score')
    .default(0)
    .notNull(),

  /**
   * Risk / External Shock
   */

  shockLevel: integer('shock_level').default(0).notNull(),
  livestockUnits: integer('livestock_units').default(0).notNull(),

  /**
   * Flexible ML Features
   */
  metadata: jsonb('metadata').$type<Record<string, unknown>>().default({}),
  /**
   * Data tracking
   */
  surveyVersion: integer('survey_version').default(1).notNull(),
  lastSurveyedAt: timestamp('last_surveyed_at'),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const farmerMlProfilesRelations = relations(
  farmerMlProfiles,
  ({ one }) => ({
    farmer: one(farmersProfiles, {
      fields: [farmerMlProfiles.farmerId],
      references: [farmersProfiles.userId],
    }),
  }),
);
