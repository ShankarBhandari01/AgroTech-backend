import { pgTable, uuid, varchar, text, timestamp, index } from 'drizzle-orm/pg-core';
import { relations } from 'drizzle-orm';
import { tenants } from '../tenants/tenant.schema';
import { regions } from '../regions/regions';
import { users } from '../users/user.schema';

export const interventions = pgTable(
  'interventions',
  {
    id: uuid('id').defaultRandom().primaryKey(),
    tenantId: uuid('tenant_id').references(() => tenants.id, { onDelete: 'cascade' }),
    title: varchar('title', { length: 255 }).notNull(),
    regionId: uuid('region_id').references(() => regions.id, { onDelete: 'set null' }),
    extensionWorkerId: uuid('extension_worker_id').references(() => users.id, { onDelete: 'set null' }),
    type: varchar('type', { length: 100 }).notNull(), // pest_control, irrigation, fertilizer, disease_management, harvest_advisory, credit_support
    status: varchar('status', { length: 50 }).default('pending').notNull(), // pending, in_progress, completed, cancelled
    scheduledDate: varchar('scheduled_date', { length: 50 }),
    notes: text('notes'),
    outcome: text('outcome'),
    createdAt: timestamp('created_at').defaultNow().notNull(),
    updatedAt: timestamp('updated_at').defaultNow().notNull(),
  },
  (table) => [
    index('interventions_tenant_idx').on(table.tenantId),
    index('interventions_region_idx').on(table.regionId),
    index('interventions_worker_idx').on(table.extensionWorkerId),
  ],
);

export const interventionsRelations = relations(interventions, ({ one }) => ({
  tenant: one(tenants, {
    fields: [interventions.tenantId],
    references: [tenants.id],
  }),
  region: one(regions, {
    fields: [interventions.regionId],
    references: [regions.id],
  }),
  worker: one(users, {
    fields: [interventions.extensionWorkerId],
    references: [users.id],
  }),
}));
