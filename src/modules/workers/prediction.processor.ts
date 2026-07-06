import { Injectable, OnModuleInit, Scope } from '@nestjs/common';

import { Worker, Job } from 'bullmq';

import { PredictionService } from '../machine-learning/service/prediction.service';

import { JOBS, QUEUES } from '../../infrastructure/bullmq/bullmq.constants';
import { LoggerService } from '../../infrastructure/logger/logger.service';

import { createRedisClient } from '../../infrastructure/bullmq/bullmq.connections';
import { ConnectionOptions } from 'bullmq';
import { ConfigService } from '@nestjs/config';
import { TelemetryService } from '../../infrastructure/observability/telemetry.service';

@Injectable({ scope: Scope.DEFAULT })
export class PredictionProcessor implements OnModuleInit {
  private connectionOptions: ConnectionOptions;
  constructor(
    private readonly aiService: PredictionService,
    private readonly ConfigService: ConfigService,
    private readonly loggerService: LoggerService,
    private readonly telemetryService: TelemetryService,
  ) {
    const redisUrl =
      this.ConfigService.get<string>('redis.url') || 'redis://localhost:6379';

    this.connectionOptions = createRedisClient(redisUrl).options;
  }

  onModuleInit() {
    const worker = new Worker(
      QUEUES.PREDICTION,

      async (job: Job) => {
        switch (job.name) {
          case JOBS.PREDICT:
            return this.processJobs(job);

          default:
            throw new Error('Unknown job');
        }
      },

      {
        connection: this.connectionOptions,

        concurrency: 5,
      },
    );

    worker.on('completed', (job) => {
      this.loggerService.info(`Job ${job.id} completed`);
    });

    worker.on('failed', (job, err) => {
      this.loggerService.error(`Job ${job?.id} failed`, err);
    });
    worker.on('ready', () => {
      this.loggerService.info('Prediction worker is ready');
    });
  }

  private async processJobs(job: Job) {
    return this.telemetryService.trace(
      'ml-prediction-job',

      async () => {
        const result = await this.aiService.watchPrediction(job.data);

        return result;
      },
      {
        queue: QUEUES.PREDICTION,
        jobId: String(job.id),
        modelType: 'agriculture-risk-model',
        source: 'bullmq-worker',
      },
    );
  }
}
