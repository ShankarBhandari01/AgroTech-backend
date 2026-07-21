export const RESOURCES = ['user', 'role', 'permission', 'farmer', 'crop', 'alert', 'report', 'map', 'settings'] as const;
export const ACTIONS = ['create', 'read', 'update', 'delete', 'manage'] as const;

export type Resource = typeof RESOURCES[number];
export type Action = typeof ACTIONS[number];

export type PermissionString = `${Resource}:${Action}`;

export const ALL_PERMISSIONS: { name: PermissionString; description: string }[] = [];

RESOURCES.forEach(resource => {
  ACTIONS.forEach(action => {
    let desc = '';
    if (action === 'manage') desc = `Full access to all ${resource} operations`;
    else desc = `Can ${action} ${resource}s`;
    
    ALL_PERMISSIONS.push({
      name: `${resource}:${action}` as PermissionString,
      description: desc
    });
  });
});
