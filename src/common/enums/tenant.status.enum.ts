export const TenantStatus = {
  ACTIVE: 'ACTIVE',
  SUSPENDED: 'SUSPENDED',
  DELETED: 'DELETED',
} as const;

export type TenantStatus = (typeof TenantStatus)[keyof typeof TenantStatus];
