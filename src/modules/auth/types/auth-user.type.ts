
export type AuthUser = {
  userId: string;
  role: 'ADMIN' | 'USER';
  tenantId: string;
};
