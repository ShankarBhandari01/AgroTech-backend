export interface CachedTenant {
  id: string;
  name: string;
  slug: string;
}

export interface CachedUserSession {
  userId: string;
  tenantId: string;
  role: string;
}
