import { Injectable, Logger } from '@nestjs/common';
import { Cron, CronExpression } from '@nestjs/schedule';
import { FarmerRepository } from '../../farmers/repository/farmer.repository';
import { PredictUseCase } from '../use-cases/predict.usecase';

@Injectable()
export class BatchInferenceCronService {
  private readonly logger = new Logger(BatchInferenceCronService.name);

  constructor(
    private readonly farmerRepository: FarmerRepository,
    private readonly predictUseCase: PredictUseCase,
  ) {}

  // Automatically runs every night at midnight
  @Cron(CronExpression.EVERY_DAY_AT_MIDNIGHT)
  async handleBatchInference() {
    this.logger.log('Starting automatic batch inference for all farmers...');
    try {
      const farmers = await this.farmerRepository.getAllFarmers();
      
      let queuedCount = 0;
      for (const farmer of farmers) {
        try {
          await this.predictUseCase.execute(farmer.id);
          queuedCount++;
        } catch (error: any) {
          this.logger.error(`Failed to queue inference for farmer ${farmer.id}: ${error.message}`);
        }
      }
      
      this.logger.log(`Completed batch inference queuing. Queued ${queuedCount} jobs out of ${farmers.length} farmers.`);
    } catch (error: any) {
      this.logger.error(`Batch inference failed: ${error.message}`);
    }
  }
}
