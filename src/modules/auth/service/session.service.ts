import { Injectable } from '@nestjs/common';
import { Trace } from '../../../common/decorators/trace.decorator';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';

import { SessionRepository } from '../repository/session.repository';

@Injectable()
export class SessionService {
  constructor(
    private readonly redisService: RedisService,
    private readonly sessionRepository: SessionRepository,
  ) {}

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

    if (sessions.length === 0) {
      // Fall back to active PostgreSQL sessions
      const dbSessions = await this.sessionRepository.findActiveSessions();
      return dbSessions.map((s) => ({
        id: s.userId,
        userId: s.userId,
        tenantId: s.tenantId,
        sessionId: s.id,
        userAgent: s.userAgent || 'Unknown Device',
        ipAddress: s.ipAddress || 'Unknown IP',
        lastActiveAt: s.lastActiveAt,
      }));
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
    // Revoke in PostgreSQL
    await this.sessionRepository.revokeUserSessions(userId);

    // Remove from Redis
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
