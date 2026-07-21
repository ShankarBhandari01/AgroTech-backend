import { Injectable } from '@nestjs/common';
import { Trace } from '../../../common/decorators/trace.decorator';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';

@Injectable()
export class SessionService {
  constructor(private readonly redisService: RedisService) {}

  @Trace('SessionService.getActiveSessions')
  async getActiveSessions() {
    const keys = await this.redisService.keys(`*${REDIS_KEYS.USER_SESSION}:*`);
    const sessions: any[] = [];
    for (const key of keys) {
      const user = await this.redisService.get<any>(key);
      if (user) {
        sessions.push(user);
      }
    }
    return sessions;
  }

  @Trace('SessionService.getOnlineUsers')
  async getOnlineUsers() {
    const keys = await this.redisService.keys('online:*');
    // Extract userId from 'online:userId'
    const userIds = keys
      .map((key) => {
        const parts = key.split(':');
        return parts.length > 1 ? parts[1] : null;
      })
      .filter((id) => id !== null);

    // De-duplicate if needed
    return [...new Set(userIds)];
  }

  @Trace('SessionService.revokeSession')
  async revokeSession(userId: string) {
    const keys = await this.redisService.keys(`${REDIS_KEYS.USER_SESSION}:*`);
    for (const key of keys) {
      const session = await this.redisService.get<any>(key);
      if (!session || session.id !== userId) continue;

      await this.redisService.delete(key);
      await this.redisService.delete(
        `${REDIS_KEYS.REFRESH_TOKEN}:${session.sessionId}`,
      );
    }
    return true;
  }
}
