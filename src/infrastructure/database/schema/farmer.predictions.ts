import {
  pgTable,
  uuid,
  integer,
  real,
  boolean,
  timestamp,
  jsonb,
  varchar,
} from 'drizzle-orm/pg-core';
import { farmers } from './farmer.schema';

export const farmerPredictions = pgTable('farmer_predictions', {
  id: uuid('id').defaultRandom().primaryKey(),

  farmerId: uuid('farmer_id')
    .references(() => farmers.id)
    .notNull(),

  modelVersion: varchar('model_version', { length: 50 }).notNull(),

  status: varchar('status', { length: 50 }).default('queued'),

  input: jsonb('input').$type<Record<string, unknown>>().notNull(),

  result: jsonb('result').$type<Record<string, unknown>>(),

  confidence: real('confidence'),

  createdAt: timestamp('created_at').defaultNow().notNull(),
});
