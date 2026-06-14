
export type AuthUser = {
  userId: string;
  role: 'ADMIN' | 'USER';
  permissions: string[];
  tenantId: string;
};
