import * as user from './user.schema';
import * as tenant from './tenant.schema';
import * as farmers from './farmer.schema';
import * as role from './role.schema';
import * as permission from './permissions.schema';
import * as rolePermissions from './role.permission.schema';
import * as crop from './crop.schema';
import * as farmersCrops from './crop.farmer.scheme';

// need to register all the schemas here to make sure they are available in the application
export const schema = {
  ...user,
  ...tenant,
  ...farmers,
  ...role,
  ...permission,
  ...rolePermissions,
  ...crop,
  ...farmersCrops,
};
