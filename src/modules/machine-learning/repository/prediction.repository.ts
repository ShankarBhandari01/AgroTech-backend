import { Injectable } from '@nestjs/common';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { PredictionStatus } from '../../../shared/constants/prediction-status';
import { eq } from 'drizzle-orm';
import { farmersProfiles } from '../../../infrastructure/database/schemas/users/farmer.schema';
import { farmerPredictions } from '../../../infrastructure/database/schemas/farmersML/farmer.predictions';

@Injectable()
export class PredictionRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
  ) {}

  async create(data: {
    bullJobId: string;
    farmerId: string;
    modelVersion: string;
    status:string;
    payload: any;
  }) {
    return this.dbExecutor.execute(async () => {
      const [prediction] = await this.dbService.db
        .insert(farmerPredictions)
        .values({
          farmerId: data.farmerId,
          modelVersion: data.modelVersion,
          input: data.payload,
          status: PredictionStatus.PENDING,
        })
        .returning();
      return prediction;
    });
  }

  async updateStatus(id: string, status: PredictionStatus) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .update(farmerPredictions)
        .set({ status })
        .where(eq(farmerPredictions.id, id));
    });
  }

  async updateProgress(id: any, evnets: any) {}

  async complete(id: string, result: any) {
    if (result && result.farmerId && result.prediction) {
      const riskScore =
        result.prediction.risk_score_percent !== undefined
          ? result.prediction.risk_score_percent
          : result.prediction.risk_score;

      await this.dbExecutor.execute(async () => {
        // Update the legacy score for UI backwards compatibility if available
        if (riskScore !== undefined) {
          await this.dbService.db
            .update(farmersProfiles)
            .set({ vulnerabilityScore: riskScore, updatedAt: new Date() })
            .where(eq(farmersProfiles.userId, result.farmerId));
        }

        // Complete the audit log
        await this.dbService.db
          .update(farmerPredictions)
          .set({
            status: PredictionStatus.COMPLETED,
            result: result,
            confidence: result.prediction.confidence || null,
          })
          .where(eq(farmerPredictions.id, id));
      });
    }
  }

  async fail(id: string, evnets: any) {
    await this.dbExecutor.execute(async () => {
      await this.dbService.db
        .update(farmerPredictions)
        .set({ status: PredictionStatus.FAILED, result: { error: evnets } })
        .where(eq(farmerPredictions.id, id));
    });
  }
}
