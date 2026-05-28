import { Injectable } from '@nestjs/common';
import { DrizzleService } from './drizzle.service';
@Injectable()
export class TransactionService {
  constructor(private readonly db: DrizzleService) {}

  run<T>(callback: (tx: any) => Promise<T>): Promise<T> {
    return this.db.getOrm().then((orm) => orm.transaction(async (tx) => callback(tx)));
  }
}
