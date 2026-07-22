import {
  pgTable,
  uuid,
  integer,
  timestamp,
  index,
  varchar,
} from 'drizzle-orm/pg-core';
import { users } from './user.schema';
import { relations } from 'drizzle-orm';

export const officeUserProfiles = pgTable('office_user_profiles', {
  id: uuid('id').defaultRandom().primaryKey(),

  userId: uuid('user_id')
    .notNull()
    .unique()
    .references(() => users.id, {
      onDelete: 'cascade',
    }),

  employeeCode: varchar('employee_code', {
    length: 50,
  }),
  jobTitle: varchar('job_title', {
    length: 100,
  }),
  department: varchar('department', {
    length: 100,
  }),
  designation: varchar('designation', {
    length: 100,
  }),
  createdAt: timestamp('created_at').defaultNow().notNull(),
  updatedAt: timestamp('updated_at').defaultNow().notNull(),
});

export const officeUserProfilesRelations = relations(
  officeUserProfiles,
  ({ one }) => ({
    user: one(users, {
      fields: [officeUserProfiles.userId],
      references: [users.id],
    }),
  }),
);