import { Injectable } from '@nestjs/common';
import { DrizzleService } from './drizzle.service';
import { DBTransaction } from '../../infrastructure/database/types/database.types';

const sleep = (ms: number) => new Promise((res) => setTimeout(res, ms));

const getBackoffDelay = (attempt: number, base = 100) => {
  const jitter = Math.random() * 50;
  return base * Math.pow(2, attempt) + jitter;
};

const isRetryableError = (error: any): boolean => {
  const code = error?.code;

  return (
    code === '40001' || // serialization failure
    code === '40P01' || // deadlock detected
    code === 'ECONNRESET' ||
    code === 'ECONNREFUSED' ||
    code === 'ETIMEDOUT'
  );
};

@Injectable()
export class TransactionService {
  constructor(private readonly dbService: DrizzleService) {}

  async run<T>(
    callback: (tx: DBTransaction) => Promise<T>,
    options?: {
      retries?: number;
      baseDelayMs?: number;
    },
  ): Promise<T> {
    const retries = options?.retries ?? 2;
    const baseDelay = options?.baseDelayMs ?? 100;

    let lastError: unknown;

    for (let attempt = 0; attempt <= retries; attempt++) {
      try {
        return await this.dbService.db.transaction(async (tx: DBTransaction) =>
          callback(tx as DBTransaction),
        );
      } catch (error) {
        lastError = error;
        
        if (!isRetryableError(error) || attempt === retries) {
          if (
            error &&
            typeof error === 'object' &&
            'cause' in error &&
            error.cause
          ) {
            throw error.cause;
          }

          if (
            error &&
            typeof error === 'object' &&
            'message' in error &&
            typeof error.message === 'string'
          ) {
            throw new Error(error.message);
          }

          throw error;
        }

        const jitter = Math.random() * 50;
        const delay = getBackoffDelay(attempt, baseDelay);
        await sleep(delay + jitter);
      }
    }

    throw lastError;
  }
}
