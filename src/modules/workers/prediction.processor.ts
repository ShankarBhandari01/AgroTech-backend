import { Injectable, OnModuleInit, Scope } from '@nestjs/common';
import { Worker, Job } from 'bullmq';
import { PredictionService } from '../machine-learning/service/prediction.service';
import { JOBS, QUEUES } from '../../infrastructure/bullmq/bullmq.constants';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { bullMqConnection } from '../../infrastructure/bullmq/bullmq.connections';
import { TelemetryService } from '../../infrastructure/observability/telemetry.service';
import { EventEmitter2 } from '@nestjs/event-emitter';

@Injectable({ scope: Scope.DEFAULT })
export class PredictionProcessor implements OnModuleInit {
  constructor(
    private readonly aiService: PredictionService,
    private readonly loggerService: LoggerService,
    private readonly telemetryService: TelemetryService,
    private readonly eventEmitter: EventEmitter2,
  ) {}

  onModuleInit() {
    const worker = new Worker(
      QUEUES.PREDICTION,

      async (job: Job) => {
        switch (job.name) {
          case JOBS.PREDICT:
            return await this.processJobs(job);

          default:
            throw new Error('Unknown job');
        }
      },

      {
        connection: bullMqConnection,
        stalledInterval: 60000,
        maxStalledCount: 2,
        concurrency: 5,
        useWorkerThreads: true,
        lockDuration: 120000,
      },
    );

    worker.on('completed', (job) => {
      this.loggerService.info(`Job ${job.id} completed`);
    });

    worker.on('failed', (job, err) => {
      this.loggerService.error(`Job ${job?.id} failed`, err);
    });

    worker.on('stalled', (jobId) => {
      this.loggerService.error(`Job ${jobId} stalled`);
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
        return {
          farmerId: job.data.farmerId,
          prediction: result,
        };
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
