import { pgTable, uuid, real, varchar, timestamp } from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';
import { crops } from './crop.schema';
import { regions } from '../regions/regions';

export const cropHealth = pgTable('crop_health', {
  id: uuid('id').defaultRandom().primaryKey(),
  regionId: uuid('region_id')
    .references(() => regions.id, { onDelete: 'cascade' })
    .notNull(),
  cropId: uuid('crop_id')
    .references(() => crops.id, { onDelete: 'cascade' })
    .notNull(),
  ndviScore: real('ndvi_score').notNull(),
  pestPressure: real('pest_pressure').notNull(),
  diseaseIncidence: real('disease_incidence').notNull(),
  yieldForecastPct: real('yield_forecast_pct').notNull(),
  stage: varchar('stage', { length: 50 }).notNull(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const cropHealthRelations = relations(cropHealth, ({ one }) => ({
  region: one(regions, {
    fields: [cropHealth.regionId],
    references: [regions.id],
  }),
  crop: one(crops, {
    fields: [cropHealth.cropId],
    references: [crops.id],
  }),
}));
