export default () => ({
  port: parseInt(process.env.PORT ?? '3000', 10),

  sessionKey: process.env.SESSION_KEY,

  ai: {
    serviceKey: process.env.AI_SERVICE_KEY,
    serviceUrl: process.env.AI_SERVICE_URL,
  },

  database: {
    url: process.env.DATABASE_URL,
  },

  jwt: {
    accessToken: {
      secret: process.env.JWT_ACCESS_SECRET!,
      algorithm: 'HS256',
      expiresIn: process.env.JWT_ACCESS_TOKEN_EXPIRE_IN!,
      issuer: 'agri-saas-api',
      audience: 'agri-saas-client',
    },

    refreshToken: {
      secret: process.env.JWT_REFRESH_SECRET!,
      algorithm: 'HS256',
      expiresIn: process.env.JWT_REFRESH_TOKEN_EXPIRE_IN!,
      issuer: 'agri-saas-api',
      audience: 'agri-saas-client',
    },
  },

  redis: {
    url: process.env.REDIS_URL,
  },
  opentelemetry: {
    serviceName: process.env.OPENTELEMETRY_SERVICE_NAME,
    exporterEndpoint: process.env.OPENTELEMETRY_EXPORTER_OTLP_ENDPOINT,
  },
  weather: {
    nasaApiUrl: process.env.NASA_WERATHER_API,
    chirpsUrl: process.env.CHIRPS_URL,
    gdoUrl: process.env.GDO_URL,
  },
});
