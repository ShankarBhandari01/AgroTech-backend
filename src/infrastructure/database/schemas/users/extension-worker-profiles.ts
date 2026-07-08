import {
  pgTable,
  uuid,
  integer,
  timestamp,
  index,
} from 'drizzle-orm/pg-core';

import { users } from './user.schema';
import { regions } from '../regions/regions';
import { relations } from 'drizzle-orm';
import { extensionWorkerSpecialties } from '../speciality/extension-worker-specialties';

export const extensionWorkerProfiles = pgTable(
  'extension_worker_profiles',
  {
    id: uuid('id').defaultRandom().primaryKey(),
    userId: uuid('user_id')
      .notNull()
      .unique()
      .references(() => users.id, {
        onDelete: 'cascade',
      }),
    regionId: uuid('region_id')
      .notNull()
      .references(() => regions.id, {
        onDelete: 'cascade',
      }),
    activeCases: integer('active_cases').default(0).notNull(),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },

  (table) => [
    index('extension_worker_region_idx').on(table.regionId),
    index('extension_worker_user_idx').on(table.userId),
  ],
);
export const extensionWorkerProfilesRelations = relations(
  extensionWorkerProfiles,
  ({ one, many }) => ({
    user: one(users, {
      fields: [extensionWorkerProfiles.userId],
      references: [users.id],
    }),

    region: one(regions, {
      fields: [extensionWorkerProfiles.regionId],
      references: [regions.id],
    }),
    specialties: many(extensionWorkerSpecialties),
  }),
);
