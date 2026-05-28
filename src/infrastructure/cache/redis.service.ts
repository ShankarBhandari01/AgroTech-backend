import { Injectable, OnModuleDestroy, OnModuleInit } from '@nestjs/common';

import { createClient, RedisClientType } from 'redis';

@Injectable()
export class RedisService implements OnModuleInit, OnModuleDestroy {
  private client!: RedisClientType;

  async onModuleInit() {
    this.client = createClient({
      url: process.env.REDIS_URL,
    });

    this.client.on('error', (err) => {
      console.error('Redis error:', err);
    });

    await this.client.connect();

    console.log('Redis connected');
  }

  async onModuleDestroy() {
    await this.client.quit();
  }

  getClient() {
    return this.client;
  }

  async set(key: string, value: unknown, ttlSeconds?: number) {
    const serialized = JSON.stringify(value);

    if (ttlSeconds) {
      await this.client.set(key, serialized, {
        EX: ttlSeconds,
      });

      return;
    }

    await this.client.set(key, serialized);
  }

  async get<T>(key: string): Promise<T | null> {
    const value = await this.client.get(key);

    if (!value) return null;

    return JSON.parse(value) as T;
  }

  async delete(key: string) {
    await this.client.del(key);
  }

  async exists(key: string) {
    return this.client.exists(key);
  }
}
