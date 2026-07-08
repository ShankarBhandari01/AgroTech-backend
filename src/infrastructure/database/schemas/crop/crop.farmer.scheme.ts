import { pgTable, uuid, timestamp, primaryKey } from 'drizzle-orm/pg-core';
import { farmersProfiles } from '../users/farmer.schema';
import { crops } from './crop.schema';
import { relations } from 'drizzle-orm/relations';

export const farmersCrops = pgTable(
  'farmers_crops',
  {
    farmerId: uuid('farmer_id')
      .references(() => farmersProfiles.userId, {
        onDelete: 'cascade',
      })
      .notNull(),

    cropId: uuid('crop_id')
      .references(() => crops.id, {
        onDelete: 'cascade',
      })
      .notNull(),

    createdAt: timestamp('created_at').defaultNow().notNull(),
  },
  (tbl) => [
    primaryKey({
      name: 'farmers_crops_pkey',
      columns: [tbl.farmerId, tbl.cropId],
    }),
  ],
);

export const farmersCropsRelations = relations(farmersCrops, ({ one }) => ({
  farmer: one(farmersProfiles, {
    fields: [farmersCrops.farmerId],
    references: [farmersProfiles.userId],
  }),

  crop: one(crops, {
    fields: [farmersCrops.cropId],
    references: [crops.id],
  }),
}));
