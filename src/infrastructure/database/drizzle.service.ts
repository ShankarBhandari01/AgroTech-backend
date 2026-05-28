import { Injectable } from '@nestjs/common';

import postgres from 'postgres';
import { drizzle } from 'drizzle-orm/postgres-js';
import { schema } from './schema/schema';
import { ConfigService } from '@nestjs/config';

@Injectable()
export class DrizzleService {
  private readonly databaseUrl: string;
  private readonly client: ReturnType<typeof postgres>;

  constructor(private readonly configService: ConfigService) {
    if (!this.configService.getOrThrow<string>('database.url')) {
      throw new Error('DATABASE_URL must be defined');
    }
    this.databaseUrl = this.configService.getOrThrow<string>('database.url');
    this.client = postgres(this.databaseUrl);
  }

  async getOrm() {
    return drizzle(this.client, { schema });
  }
}
