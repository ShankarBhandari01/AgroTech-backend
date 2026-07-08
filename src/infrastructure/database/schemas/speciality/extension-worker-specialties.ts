import { pgTable, uuid, primaryKey, timestamp } from 'drizzle-orm/pg-core';
import { extensionWorkerProfiles } from '../users/extension-worker-profiles';
import { specialties } from './specialties.schema';
import { relations } from 'drizzle-orm';

export const extensionWorkerSpecialties = pgTable(
  'extension_worker_specialties',
  {
    workerId: uuid('worker_id')
      .notNull()
      .references(() => extensionWorkerProfiles.id, {
        onDelete: 'cascade',
      }),

    specialtyId: uuid('specialty_id')
      .notNull()
      .references(() => specialties.id, {
        onDelete: 'cascade',
      }),

    createdAt: timestamp('created_at').defaultNow().notNull(),
  },

  (table) => [
    primaryKey({
      columns: [table.workerId, table.specialtyId],
    }),
  ],
);
export const extensionWorkerSpecialtiesRelations = relations(
  extensionWorkerSpecialties,
  ({ one }) => ({
    worker: one(extensionWorkerProfiles, {
      fields: [extensionWorkerSpecialties.workerId],
      references: [extensionWorkerProfiles.id],
    }),

    specialty: one(specialties, {
      fields: [extensionWorkerSpecialties.specialtyId],
      references: [specialties.id],
    }),
  }),
);
