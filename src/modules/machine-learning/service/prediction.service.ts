import { Injectable } from '@nestjs/common';

import { PredictDto } from '../dto/predict.dto';
import { MLService } from '../../../integrations/ML/ML.client';
import { PredictionRepository } from '../repository/prediction.repository';

@Injectable()
export class PredictionService {
  constructor(
    private readonly aiClient: MLService,
    private readonly repo: PredictionRepository,
  ) {}

  async watchPrediction(dto: PredictDto) {
    const prediction = await this.aiClient.predict(dto);
    return prediction;
  }

  async updateStatus(jobId: string, data: any) {

  }
  async saveResult(jobId: string, data: any) {
    
  }
}
