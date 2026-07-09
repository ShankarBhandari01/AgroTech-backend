import { ConnectionOptions, JobsOptions, Queue } from 'bullmq';
// redis host is the server location not the full url
export const bullMqConnection: ConnectionOptions = {
  host: process.env.REDIS_HOST ?? 'localhost',
  port: Number(process.env.REDIS_PORT ?? 6379),
  password: process.env.REDIS_PASSWORD,
  maxRetriesPerRequest: null,
  enableReadyCheck: true,
};

export const createQueueProducerConnection = (
  queueName: string,
  connection: ConnectionOptions = bullMqConnection,
  defaultJobOptions?: JobsOptions,
) => {
  return new Queue(queueName, {
    connection,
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
