import { Injectable } from '@nestjs/common';

import { AiClient } from './clients/ai.client';
import { PredictDto } from './dto/predict.dto';

@Injectable()
export class AiService {
  constructor(
    private readonly aiClient: AiClient,
  ) {}

  async watchPrediction(dto: PredictDto) {
    const prediction = await this.aiClient.watchPrediction(dto);
    return prediction;
  }
}
