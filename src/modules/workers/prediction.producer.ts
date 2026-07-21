import { Injectable, OnModuleDestroy, OnModuleInit } from '@nestjs/common';
import { EventEmitter2 } from '@nestjs/event-emitter';
import { Queue, QueueEvents } from 'bullmq';
import { JOBS, QUEUES } from '../../infrastructure/bullmq/bullmq.constants';
import {
  createQueueProducerConnection,
  bullMqConnection,
} from '../../infrastructure/bullmq/bullmq.connections';
import { PredictPayload } from '../machine-learning/interfaces/prediction.interface';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { PredictionEvents } from '../../common/events/prediction.events';
import { PredictionRepository } from '../machine-learning/repository/prediction.repository';
import { PredictionStatus } from '../../shared/constants/prediction-status';

@Injectable()
export class PredictionProducer implements OnModuleInit, OnModuleDestroy {
  private readonly queue: Queue;
  private readonly queueEvents: QueueEvents;

  constructor(
    private readonly loggerService: LoggerService,
    private readonly eventEmitter: EventEmitter2,
    private readonly predictionRepository: PredictionRepository,
  ) {
    this.queue = createQueueProducerConnection(QUEUES.PREDICTION);
    this.queueEvents = new QueueEvents(QUEUES.PREDICTION, {
      connection: bullMqConnection,
    });
  }

  async enqueuePrediction(data: PredictPayload) {
    // this can be removed as PredictionEvents.REQUESTED events is listend
    // in the eventlistner where log is created
    //  Log the prediction to the database audit table first
    const predictionRecord = await this.predictionRepository.create({
      bullJobId: '',
      farmerId: data.farmerId,
      modelVersion: 'v1.0',
      status: PredictionStatus.QUEUED,
      payload: data,
    });

    // Enqueue using the database record ID as the jobId
    const job = await this.queue.add(JOBS.PREDICT, data, {
      priority: 1,
      attempts: 3,
      jobId: predictionRecord.id, // Link BullMQ job to Database UUID
    });

    // 3. Send events
    await this.eventEmitter.emitAsync(PredictionEvents.REQUESTED, {
      job: job.id,
      farmerId: data.farmerId,
      data: data,
    });
    return job;
  }
  async getPredictionStatus(jobId: string) {
    const job = await this.queue.getJob(jobId);
    if (!job) {
      throw new Error('Job not found');
    }
    return {
      id: job.id,
      state: await job.getState(),
      result: job.returnvalue,
      failedReason: job.failedReason,
    };
  }

  onModuleInit() {
    this.queueEvents.on('active', ({ jobId }) => {
      this.loggerService.info(`[QUEUE] Job ${jobId} started`);

      this.eventEmitter.emit(PredictionEvents.STARTED, {
        jobId,
      });
    });

    this.queueEvents.on('completed', ({ jobId, returnvalue }) => {
      this.loggerService.info(`[QUEUE] Job ${jobId} completed`);
      this.loggerService.info(`Result: ${JSON.stringify(returnvalue)}`);

      this.eventEmitter.emit(PredictionEvents.COMPLETED, {
        jobId: jobId,
        results: returnvalue,
      });
    });

    this.queueEvents.on('failed', ({ jobId, failedReason }) => {
      this.loggerService.error(`[QUEUE] Job ${jobId} failed`);
      this.loggerService.error(`Reason: ${JSON.stringify(failedReason)}`);

      this.eventEmitter.emit(PredictionEvents.FAILED, {
        jobId: jobId,
        results: failedReason,
      });
    });
    this.queueEvents.on('progress', ({ jobId, data }) => {
      this.loggerService.info(
        `[QUEUE] Job ${jobId} progress, data: ${JSON.stringify(data)}`,
      );

      this.eventEmitter.emit(PredictionEvents.PROCESSING, {
        jobId: jobId,
        results: data,
      });
    });

    this.queueEvents.on('stalled', ({ jobId }) => {
      this.loggerService.warn(`[QUEUE] Job ${jobId} stalled`);
    });
  }
  async onModuleDestroy() {
    await this.queueEvents.close();
    await this.queue.close();
  }
}
