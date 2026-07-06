import { Injectable } from '@nestjs/common';
import { PredictDto } from '../dto/predict.dto';
import { PredictionProducer } from './prediction.producer';
import { Trace } from '../../../common/decorators/trace.decorator';

@Injectable()
export class PredictUseCase {
  constructor(private readonly predictionProducer: PredictionProducer) {}
  
  @Trace('PredictUseCase.enqueuePrediction')
  async enqueuePrediction(dto: PredictDto) {
    const job = await this.predictionProducer.enqueuePrediction(dto);
    return job;
  }

  @Trace('PredictUseCase.getPredictionStatus')
  async getPredictionStatus(jobId: string) {
    const status = await this.predictionProducer.getPredictionStatus(jobId);
    return status;
  }
}
