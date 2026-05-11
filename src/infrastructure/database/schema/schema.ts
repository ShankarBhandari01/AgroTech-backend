import * as user from './user.schema';
import * as tenant from './tenant.schema';
import * as farmers  from './farmer.schema';

export const schema = {
  ...user,
  ...tenant,
  ...farmers
};
