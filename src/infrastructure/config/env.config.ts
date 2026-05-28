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
    secret: process.env.JWT_SECRET,
  },

  redis: {
    url: process.env.REDIS_URL,
  },
  opentelemetry: {
    serviceName: process.env.OPENTELEMETRY_SERVICE_NAME,
    exporterEndpoint: process.env.OPENTELEMETRY_EXPORTER_OTLP_ENDPOINT,
  },
});
