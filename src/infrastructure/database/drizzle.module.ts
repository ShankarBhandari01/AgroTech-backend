import { Global, Module } from '@nestjs/common';
import { DrizzleService } from './drizzle.service';
import { TransactionService } from './transaction.service';
import { LoggerService } from '../logger/logger.service';

@Global()
@Module({
  providers: [DrizzleService, TransactionService, LoggerService],
  exports: [DrizzleService, TransactionService, LoggerService],
})
export class DrizzleModule {}
