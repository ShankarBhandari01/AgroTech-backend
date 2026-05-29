import { ExtractTablesWithRelations } from 'drizzle-orm/relations';
import { schema } from '../schema/schema';
import { PgTransaction } from 'drizzle-orm/pg-core/session';

export type DBTransaction = PgTransaction<
  any,
  typeof schema,
  ExtractTablesWithRelations<typeof schema>
>;
