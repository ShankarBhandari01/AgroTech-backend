import { Injectable } from '@nestjs/common';
import { PredictDto } from '../dto/predict.dto';
import { PredictionProducer } from '../../workers/prediction.producer';
import { Trace } from '../../../common/decorators/trace.decorator';
import { FarmerRepository } from '../../farmers/repository/farmer.repository';

@Injectable()
export class PredictUseCase {
  constructor(
    private readonly farmerRepo: FarmerRepository,
    private readonly predictionProducer: PredictionProducer,
  ) {}

  @Trace('PredictUseCase.createPrediction')
  async execute(farmerId: string, modelName?: string, modelAlias?: string) {
    // Basic verification that the farmer exists
    const farmer = await this.farmerRepo.getFarmerById(farmerId);
    if (!farmer) {
      throw new Error('Farmer not found');
    }

    const predictDto = new PredictDto(farmerId, modelName, modelAlias);
    return this.enqueuePrediction(predictDto);
  }

  @Trace('PredictUseCase.enqueuePrediction')
  private async enqueuePrediction(dto: PredictDto) {
    const job = await this.predictionProducer.enqueuePrediction(dto);
    return {
      jobId: job.id,
      status: 'queued',
    };
  }

  @Trace('PredictUseCase.getPredictionStatus')
  async getPredictionStatus(jobId: string) {
    const status = await this.predictionProducer.getPredictionStatus(jobId);
    return {
      jobId,
      status,
    };
  }
}
