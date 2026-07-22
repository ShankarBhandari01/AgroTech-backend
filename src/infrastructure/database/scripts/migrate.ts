import { EnterpriseMigrationRunner } from '../migration.runner';

async function main() {
  const databaseUrl = process.env.DATABASE_URL || 'postgresql://postgres:password@localhost:5432/agrotech';
  const migrationsFolder = process.env.MIGRATIONS_FOLDER || './src/infrastructure/database/migrations';

  console.log('=== Enterprise SaaS Database Migration CLI ===');
  const result = await EnterpriseMigrationRunner.runMigrations(databaseUrl, migrationsFolder);

  if (!result.success) {
    console.error('Migration failed. Exiting process with code 1.');
    process.exit(1);
  }

  console.log('Migration step completed smoothly.');
  process.exit(0);
}

main().catch((err) => {
  console.error('Fatal migration error:', err);
  process.exit(1);
});
