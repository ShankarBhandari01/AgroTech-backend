import { Injectable } from '@nestjs/common';
import {
  PredictionEvents,
} from '../../../common/events/prediction.events';
import { PredictionRepository } from '../repository/prediction.repository';
import { OnEvent } from '@nestjs/event-emitter';
import { PredictionStatus } from '../../../shared/constants/prediction-status';

@Injectable()
export class PredictionListener {
  constructor(private readonly repository: PredictionRepository) {}

  @OnEvent(PredictionEvents.REQUESTED)
  async requested(event: any) {
    await this.repository.create({
      bullJobId: event.jobId,
      farmerId: event.farmerId,
        modelVersion: 'v1.0',
      status: PredictionStatus.QUEUED,
      payload: event.payload,
    });
  }

  @OnEvent(PredictionEvents.STARTED)
  async started(event: any) {
    await this.repository.updateStatus(event.jobId, PredictionStatus.RUNNING);
  }

  @OnEvent(PredictionEvents.PROCESSING)
  async processing(event: any) {
    await this.repository.updateProgress(event.jobId, event.progress);
  }

  @OnEvent(PredictionEvents.COMPLETED)
  async completed(event: any) {
    await this.repository.complete(event.jobId, event.results);
  }

  @OnEvent(PredictionEvents.FAILED)
  async failed(event: any) {
    await this.repository.fail(event.jobId, event.error);
  }
}
