import { relations } from 'drizzle-orm';
import { pgTable, uuid, varchar, integer, decimal } from 'drizzle-orm/pg-core';
import { extensionWorkerProfiles } from '../users/extension-worker-profiles';
import { cropHealth } from '../crop/crop-health.schema';

export const regions = pgTable('regions', {
  id: uuid('id').primaryKey().defaultRandom(),
  name: varchar('name', { length: 255 }).notNull(),
  district: varchar('district', { length: 255 }).notNull(),
  latitude: decimal('latitude', { precision: 10, scale: 7 }).notNull(),
  longitude: decimal('longitude', { precision: 10, scale: 7 }).notNull(),
  areaHectares: integer('area_hectares').notNull(),
  farmersCount: integer('farmers_count').notNull(),
});

export const regionRelations = relations(regions, ({ many }) => ({
  extensionWorkers: many(extensionWorkerProfiles),
  cropHealth: many(cropHealth),
}));
