import { pgTable, uuid, varchar, timestamp } from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';
import { farmersCrops } from './crop.farmer.scheme';
import { cropHealth } from './crop-health.schema';

export const crops = pgTable('crops', {
  id: uuid('id').defaultRandom().primaryKey(),
  name: varchar('name', { length: 100 }).notNull().unique(),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});

export const cropsRelations = relations(crops, ({ many }) => ({
  farmers: many(farmersCrops),
  cropHealth: many(cropHealth),
}));
