import IORedis from 'bullmq/node_modules/ioredis';
import { JobsOptions, Queue } from 'bullmq';

export const createRedisClient = (redisUrl: string): IORedis => {
  return new IORedis(redisUrl, {
    maxRetriesPerRequest: null,
    enableReadyCheck: true,
    retryStrategy: (times) => Math.min(times * 50, 2000),
  });
};

export const createQueueProducerConnection = (
  queueName: string,
  redis: IORedis,
  defaultJobOptions?: JobsOptions,
) => {
  return new Queue(queueName, {
    connection: redis,
    defaultJobOptions: defaultJobOptions ?? {
      attempts: 3,
      backoff: {
        type: 'exponential',
        delay: 2000,
      },
      removeOnComplete: 100,
      removeOnFail: 1000,
    },
  });
};
