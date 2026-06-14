import IORedis from 'ioredis';
import { ConnectionOptions, Queue } from 'bullmq';
import { QUEUES } from './bullmq.constants';

export const createBullMQConnection = (redisUrl: string): IORedis => {
  return new IORedis(redisUrl, {
    maxRetriesPerRequest: null,

    enableReadyCheck: true,

    retryStrategy(times) {
      return Math.min(times * 50, 2000);
    },
  });
};

export const createQueueProducerConnection = (
  queue_name: string,
  redisConnection: ConnectionOptions,
  defaultJobOptions = {
    attempts: 3,
    backoff: {
      type: 'exponential',
      delay: 2000,
    },
    removeOnComplete: 100,
    removeOnFail: 1000,
  },
) => {
  return new Queue(queue_name, {
    connection: redisConnection,
    defaultJobOptions,
  });
};
