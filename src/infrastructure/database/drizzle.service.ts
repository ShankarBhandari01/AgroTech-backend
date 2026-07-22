import { Injectable, OnModuleInit, OnModuleDestroy } from '@nestjs/common';

import postgres from 'postgres';
import { drizzle } from 'drizzle-orm/postgres-js';
import { schema } from './schemas/schema';
import { ConfigService } from '@nestjs/config';
import { LoggerService } from '../logger/logger.service';
import { EnterpriseMigrationRunner } from './migration.runner';

@Injectable()
export class DrizzleService implements OnModuleInit, OnModuleDestroy {
  private readonly client: any;
  public readonly db: any;
  private readonly databaseUrl: string;

  constructor(
    private readonly configService: ConfigService,
    private readonly logger: LoggerService,
  ) {
    if (!this.configService.getOrThrow<string>('database.url')) {
      this.logger.error('DATABASE_URL is not defined in environment variables');
      throw new Error('DATABASE_URL must be defined');
    }
    this.databaseUrl = this.configService.getOrThrow<string>('database.url');
    this.client = postgres(this.databaseUrl, {
      max: 20,
      idle_timeout: 20,
      connect_timeout: 10,
    });

    this.db = drizzle(this.client, {
      schema,
    });
  }

  async onModuleInit() {
    this.logger.info('DrizzleService initializing...');
    try {
      await this.client`SELECT 1`;
      this.logger.info('Database connected successfully');

      // Zero-downtime transactional migration runner with advisory lock (Stripe/Uber pattern)
      if (process.env.AUTO_MIGRATE !== 'false') {
        const migrationRes = await EnterpriseMigrationRunner.runMigrations(this.databaseUrl);
        if (!migrationRes.success) {
          this.logger.error(`Auto-migration warning: ${migrationRes.error}`);
        }
      }

      this.logger.info('DrizzleService initialized');
    } catch (error) {
      this.logger.error('Failed to connect to database', error);
      this.logger.info('Failed to initialize DrizzleService');
      process.exit(1); // Exit the application if database connection fails
    }
  }

  async onModuleDestroy() {
    await this.client.end();
    this.logger.info('Database connection closed');
  }
}
