import { defineConfig } from 'drizzle-kit';

export default defineConfig({
  schema: './src/infrastructure/database/schema',
  out: './src/infrastructure/database/migrations',

  dialect: 'postgresql',

  dbCredentials: {
    url:
      process.env.DATABASE_URL ??
      'postgresql://postgres:password@localhost:5432/agrotech',
  },
});
