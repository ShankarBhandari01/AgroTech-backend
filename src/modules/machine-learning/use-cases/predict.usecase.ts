import { Injectable } from '@nestjs/common';
import { PredictDto } from '../dto/predict.dto';
import { PredictionProducer } from './prediction.producer';
import { Trace } from '../../../common/decorators/trace.decorator';
import { FarmerRepository } from '../../farmers/repository/farmer.repository';
import { PredictionFeatureBuilder } from '../feature-engineering/mapper/farmer-to-predict-dto.mapper';

@Injectable()
export class PredictUseCase {
  constructor(
    private readonly farmerRepo: FarmerRepository,
    private readonly farmerFeatureMapper: PredictionFeatureBuilder,
    private readonly predictionProducer: PredictionProducer,
  ) {}

  async createPrediction(farmerId: string) {
    const farmer = await this.farmerRepo.getFarmerById(farmerId);

    if (!farmer) {
      throw new Error('Farmer not found');
    }
    const farmerMlProfile =
      await this.farmerRepo.getFarmerMlProfileByFarmerId(farmerId);

    if (!farmerMlProfile) {
      throw new Error('Farmer ML profile not found');
    }
    // Map farmer and farmerMlProfile to PredictDto
    // latest weather data can be fetched from weather service

    const predictDto = this.farmerFeatureMapper.toPredictDto(
      farmer,
      farmerMlProfile,
    );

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
