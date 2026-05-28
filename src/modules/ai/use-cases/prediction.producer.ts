import { Injectable, OnModuleDestroy, OnModuleInit } from '@nestjs/common';

import { ConnectionOptions, Queue, QueueEvents } from 'bullmq';

import { JOBS, QUEUES } from '../../../infrastructure/bullmq/bullmq.constants';

import { createBullMQConnection } from '../../../infrastructure/bullmq/bullmq.connections';
import { PredictPayload } from '../interfaces/prediction.interface';
import { ConfigService } from '@nestjs/config';
import { TelemetryService } from '../../../infrastructure/observability/telemetry.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';

@Injectable()
export class PredictionProducer implements OnModuleInit, OnModuleDestroy {
  private readonly queue: Queue;
  private readonly queueEvents!: QueueEvents;
  private readonly connectionOptions: ConnectionOptions;
  private readonly redisUrl: string;

  constructor(
    private readonly configService: ConfigService,
    private readonly loggerService: LoggerService,
    private readonly telemetryService: TelemetryService,
  ) {
    this.redisUrl =
      this.configService.get<string>('redis.url') || 'redis://localhost:6379';
    this.connectionOptions = createBullMQConnection(this.redisUrl).options;

    this.queue = new Queue(QUEUES.PREDICTION, {
      connection: this.connectionOptions,

      defaultJobOptions: {
        attempts: 3,

        backoff: {
          type: 'exponential',
          delay: 2000,
        },

        removeOnComplete: 100,

        removeOnFail: 1000,
      },
    });
    this.queueEvents = new QueueEvents(QUEUES.PREDICTION, {
      connection: this.connectionOptions,
    });
  }

  async enqueuePrediction(data: PredictPayload) {
    return this.queue.add(JOBS.PREDICT, data, {
      priority: 1,
    });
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
    this.queueEvents.on('completed', ({ jobId, returnvalue }) => {
      this.loggerService.info(`[QUEUE] Job ${jobId} completed`);
      this.loggerService.info(`Result: ${JSON.stringify(returnvalue)}`);
      // emit websocket / update DB / analytics
    });

    this.queueEvents.on('failed', ({ jobId, failedReason }) => {
      this.loggerService.error(`[QUEUE] Job ${jobId} failed`);
      this.loggerService.error(`Reason: ${JSON.stringify(failedReason)}`);
    });
    this.queueEvents.on('progress', ({ jobId, data }) => {
      this.loggerService.info(
        `[QUEUE] Job ${jobId} progress, data: ${JSON.stringify(data)}`,
      );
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
