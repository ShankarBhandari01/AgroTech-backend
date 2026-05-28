import { Injectable } from '@nestjs/common';
import { PredictDto } from '../dto/predict.dto';
import { PredictionProducer } from './prediction.producer';

@Injectable()
export class PredictUseCase {
  constructor(private readonly predictionProducer: PredictionProducer) {}

  async enqueuePrediction(dto: PredictDto) {
    const job = await this.predictionProducer.enqueuePrediction(dto);
    return job;
  }
  async getPredictionStatus(jobId: string) {
    const status = await this.predictionProducer.getPredictionStatus(jobId);
    return status;
  }

  
}
