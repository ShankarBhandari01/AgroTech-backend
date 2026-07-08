import { relations } from 'drizzle-orm';
import { pgTable, uuid, varchar, timestamp } from 'drizzle-orm/pg-core';
import { extensionWorkerSpecialties } from './extension-worker-specialties';

export const specialties = pgTable('specialties', {
  id: uuid('id').defaultRandom().primaryKey(),
  name: varchar('name', {
    length: 100,
  })
    .notNull()
    .unique(),
  description: varchar('description', {
    length: 255,
  }),
  createdAt: timestamp('created_at').defaultNow().notNull(),
});

export const specialtiesRelations = relations(specialties, ({ many }) => ({
  workers: many(extensionWorkerSpecialties),
}));
