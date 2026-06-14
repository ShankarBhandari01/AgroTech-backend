import * as user from './user.schema';
import * as tenant from './tenant.schema';
import * as farmers from './farmer.schema';
import * as dataCollectorScheme from './data.collector';
import * as role from './role.schema';
import * as permission from './permissions.schema';
import * as rolePermissions from './role.permission.schema';

// need to register all the schemas here to make sure they are available in the application
export const schema = {
  ...user,
  ...tenant,
  ...farmers,
  ...dataCollectorScheme,
  ...role,
  ...permission,
  ...rolePermissions,
};
