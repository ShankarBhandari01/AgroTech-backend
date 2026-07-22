import postgres from 'postgres';
import { drizzle } from 'drizzle-orm/postgres-js';
import { migrate } from 'drizzle-orm/postgres-js/migrator';
import * as fs from 'fs';
import * as path from 'path';
import * as crypto from 'crypto';

const ADVISORY_LOCK_ID = 84920492;

export interface MigrationResult {
  success: boolean;
  durationMs: number;
  error?: string;
}

export class EnterpriseMigrationRunner {
  /**
   * Run PostgreSQL migrations with transactional advisory locking.
   * Supports zero-downtime automated deployment, lock safety across multi-pod Kubernetes clusters,
   * and automatic baseline initialization for existing database instances.
   */
  static async runMigrations(
    databaseUrl: string,
    migrationsFolder: string = './src/infrastructure/database/migrations'
  ): Promise<MigrationResult> {
    const startTime = Date.now();
    console.log('[EnterpriseMigrationRunner] Connecting to database for migration check...');

    // Migration connection with max 1 connection to avoid pool overhead
    const migrationClient = postgres(databaseUrl, { max: 1 });
    const db = drizzle(migrationClient);

    try {
      // Acquire PostgreSQL Advisory Lock
      console.log(`[EnterpriseMigrationRunner] Acquiring advisory lock (${ADVISORY_LOCK_ID})...`);
      await migrationClient`SELECT pg_advisory_lock(${ADVISORY_LOCK_ID})`;
      console.log('[EnterpriseMigrationRunner] Advisory lock acquired successfully.');

      // Ensure drizzle migration schema & tracking table exist
      await migrationClient`CREATE SCHEMA IF NOT EXISTS drizzle`;
      await migrationClient`
        CREATE TABLE IF NOT EXISTS drizzle.__drizzle_migrations (
          id SERIAL PRIMARY KEY,
          hash text NOT NULL,
          created_at bigint
        )
      `;

      // Baseline Check: If database tables exist but __drizzle_migrations is empty, baseline current journal entries
      const migrationRows = await migrationClient`SELECT count(*)::int as count FROM drizzle.__drizzle_migrations`;
      const tableCheck = await migrationClient`
        SELECT count(*)::int as count FROM information_schema.tables WHERE table_schema = 'public' AND table_name = 'users'
      `;

      const currentCount = migrationRows[0]?.count || 0;
      const usersTableExists = (tableCheck[0]?.count || 0) > 0;

      if (currentCount === 0 && usersTableExists) {
        console.log('[EnterpriseMigrationRunner] Existing database schema detected. Initializing migration baseline...');
        const journalPath = path.join(migrationsFolder, 'meta', '_journal.json');

        if (fs.existsSync(journalPath)) {
          const journal = JSON.parse(fs.readFileSync(journalPath, 'utf8'));
          const entries = journal.entries || [];

          for (const entry of entries) {
            const sqlPath = path.join(migrationsFolder, `${entry.tag}.sql`);
            if (fs.existsSync(sqlPath)) {
              const content = fs.readFileSync(sqlPath, 'utf8');
              const hash = crypto.createHash('sha256').update(content).digest('hex');

              await migrationClient`
                INSERT INTO drizzle.__drizzle_migrations (hash, created_at)
                VALUES (${hash}, ${entry.when})
              `;
              console.log(`[EnterpriseMigrationRunner] Baselined migration: ${entry.tag}`);
            }
          }
        }
      }

      // Run Drizzle ORM Migrations for any pending SQL files
      console.log(`[EnterpriseMigrationRunner] Executing pending migrations from: ${migrationsFolder}`);
      await migrate(db, { migrationsFolder });

      const durationMs = Date.now() - startTime;
      console.log(`[EnterpriseMigrationRunner] Migrations verified and up to date in ${durationMs}ms.`);

      return { success: true, durationMs };
    } catch (error: any) {
      const durationMs = Date.now() - startTime;
      console.error('[EnterpriseMigrationRunner] Migration runner encountered an error:', error.message);
      return { success: false, durationMs, error: error.message };
    } finally {
      try {
        // Release Advisory Lock & Close Client Connection
        await migrationClient`SELECT pg_advisory_unlock(${ADVISORY_LOCK_ID})`;
        console.log('[EnterpriseMigrationRunner] Advisory lock released.');
      } catch (unlockErr: any) {
        console.warn('[EnterpriseMigrationRunner] Advisory lock release warning:', unlockErr.message);
      }
      await migrationClient.end();
    }
  }
}
