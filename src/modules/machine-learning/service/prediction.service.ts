import { Injectable } from '@nestjs/common';

import { PredictDto } from '../dto/predict.dto';
import { MLService } from '../../../integrations/ML/ML.client';

@Injectable()
export class PredictionService {
  constructor(private readonly aiClient: MLService) {}

  async watchPrediction(dto: PredictDto) {
    const prediction = await this.aiClient.predict(dto);
    return prediction;
  }
}
