import * as user from './users/user.schema';
import * as tenant from './tenants/tenant.schema';
import * as tenantSettings from './tenants/tenant-settings.schema';
import * as farmers from './users/farmer.schema';
import * as role from './roles/role.schema';
import * as permission from './roles/permissions.schema';
import * as rolePermissions from './roles/role.permission.schema';
import * as crop from './crop/crop.schema';
import * as farmersCrops from './crop/crop.farmer.scheme';
import * as cropHealth from './crop/crop-health.schema';
import * as farmerMlProfiles from './farmersML/farmer-ml-profiles.schema';
import * as farmerPredictions from './farmersML/farmer.predictions';
import * as regions from './regions/regions';
import * as userRoles from './roles/user.roles';
import * as extensionWorkerSpecialties from './speciality/extension-worker-specialties';
import * as specialties from './speciality/specialties.schema';
import * as extensionWorkerProfiles from './users/extension-worker-profiles';
import * as officeUserProfiles from './users/office-user-profiles';
import * as modules from './roles/modules.schema';
import * as userSessions from './users/session.schema';
import * as userActivityLogs from './users/activity-log.schema';
import * as interventions from './interventions/interventions.schema';

// need to register all the schemas here to make sure they are available in the application
export const schema = {
  ...tenant,
  ...tenantSettings,
  ...user,
  ...farmers,
  ...role,
  ...permission,
  ...rolePermissions,
  ...crop,
  ...farmersCrops,
  ...cropHealth,
  ...farmerMlProfiles,
  ...farmerPredictions,
  ...regions,
  ...userRoles,
  ...extensionWorkerSpecialties,
  ...specialties,
  ...extensionWorkerProfiles,
  ...officeUserProfiles,
  ...modules,
  ...userSessions,
  ...userActivityLogs,
  ...interventions,
};
