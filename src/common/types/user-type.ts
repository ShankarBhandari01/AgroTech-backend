
export interface User {
  id: string;
  email: string;
  passwordHash: string;
  tenantId: string;
  role: 'ADMIN' | 'USER';
}
