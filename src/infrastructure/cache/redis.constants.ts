export const REDIS_KEYS = {
  REFRESH_TOKEN: 'refresh',
  OTP: 'otp',
  TENANT: 'tenant',
  USER_SESSION: 'session',
  USER_SESSIONS_SET: 'user-sessions',
};

export const REDIS_TTL = {
  OTP: 60 * 5,
  REFRESH_TOKEN: 60 * 60 * 24 * 7,
  USER_SESSION: 60 * 60 * 24, // 24 hours
};
