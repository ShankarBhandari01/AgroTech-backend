import { Global, Module } from '@nestjs/common';
import { DrizzleService } from './drizzle.service';
import { TransactionService } from './transaction.service';

@Global()
@Module({
  providers: [DrizzleService, TransactionService],
  exports: [DrizzleService, TransactionService],
})
export class DrizzleModule {}
