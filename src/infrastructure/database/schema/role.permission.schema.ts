import { pgTable, uuid, primaryKey } from 'drizzle-orm/pg-core';

import { roles } from './role.schema';
import { permissions } from './permissions.schema';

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
