import { pgTable, uuid, primaryKey } from 'drizzle-orm/pg-core';

import { roles } from './role.schema';
import { permissions } from './permissions.schema';
import { relations } from 'drizzle-orm';

export const rolePermissions = pgTable(
  'role_permissions',
  {
    roleId: uuid('role_id')
      .references(() => roles.id, {
        onDelete: 'cascade',
      })
      .notNull(),

    permissionId: uuid('permission_id')
      .references(() => permissions.id, {
        onDelete: 'cascade',
      })
      .notNull(),
  },
  (table) => [
    primaryKey({
      name: 'role_permissions_pkey',
      columns: [table.roleId, table.permissionId],
    }),
  ],
);

export const rolePermissionsRelations = relations(
  rolePermissions,
  ({ one }) => ({
    role: one(roles, {
      fields: [rolePermissions.roleId],
      references: [roles.id],
    }),

    permission: one(permissions, {
      fields: [rolePermissions.permissionId],
      references: [permissions.id],
    }),
  }),
);
