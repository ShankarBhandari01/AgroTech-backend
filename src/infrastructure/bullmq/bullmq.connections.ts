import IORedis from 'ioredis';

export const createBullMQConnection = (redisUrl: string): IORedis => {
  return new IORedis(redisUrl, {
    maxRetriesPerRequest: null,

    enableReadyCheck: false,

    retryStrategy(times) {
      return Math.min(times * 50, 2000);
    },
  });
};
