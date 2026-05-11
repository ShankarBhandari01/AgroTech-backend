import { Injectable } from '@nestjs/common';

import postgres from 'postgres';
import { drizzle } from 'drizzle-orm/postgres-js';
import { schema } from './schema/schema';

@Injectable()
export class DrizzleService {
  private readonly client = postgres(process.env.DATABASE_URL!);

  public orm = drizzle(this.client, { schema });
}
