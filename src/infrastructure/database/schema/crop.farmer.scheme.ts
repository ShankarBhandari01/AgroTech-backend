import { pgTable, uuid, timestamp, primaryKey } from 'drizzle-orm/pg-core';
import { farmers } from './farmer.schema';
import { crops } from './crop.schema';
import { relations } from 'drizzle-orm/relations';

export const farmersCrops = pgTable(
  'farmers_crops',
  {
    id: uuid('id').defaultRandom().primaryKey(),
    farmerId: uuid('farmer_id')
      .references(() => farmers.id, {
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
  farmer: one(farmers, {
    fields: [farmersCrops.farmerId],
    references: [farmers.id],
  }),

  crop: one(crops, {
    fields: [farmersCrops.cropId],
    references: [crops.id],
  }),
}));
