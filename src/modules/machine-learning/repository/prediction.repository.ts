import { Injectable } from '@nestjs/common';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { PredictionStatus } from '../../../shared/constants/prediction-status';

@Injectable()
export class PredictionRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
  ) {}

  async create(data: any) {}
  async updateStatus(data: any, status: PredictionStatus) {}
  async updateProgress(id: any, evnets: any) {}
  async complete(id: any, evnets: any) {}
  async fail(id: any, evnets: any) {}
}
