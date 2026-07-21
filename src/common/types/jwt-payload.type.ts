export type JwtPayload = {
  sub: string;
  tenantId: string;
  /**
   * Lightweight list of role names only. The full roles/permissions tree is
   * NOT embedded in the token to keep it small; it is resolved server-side
   * per request from the cached session (see JwtStrategy).
   */
  roleNames: string[];
  sessionId: string;
};
