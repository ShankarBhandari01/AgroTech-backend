export enum PermissionEnum {
  // Global wildcard for Super Admins
  ALL = '*:*',

  // User Management
  USERS_MANAGE = 'users:manage',
  USERS_READ = 'users:read',

  // Roles & Permissions Management
  ROLES_MANAGE = 'roles:manage',
  ROLES_READ = 'roles:read',

  // Farmers Management
  FARMERS_REVIEW = 'farmers:review', // Approve/reject farmers
  FARMERS_MANAGE = 'farmers:manage', // Create/edit farmers
  FARMERS_READ = 'farmers:read',

  // Settings
  SETTINGS_MANAGE = 'settings:manage',
  SETTINGS_READ = 'settings:read',
}
