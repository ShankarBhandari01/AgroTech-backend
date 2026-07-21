import { Injectable } from '@nestjs/common';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { UserRepository } from '../repository/user.repository';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import {
  REDIS_KEYS,
  REDIS_TTL,
} from '../../../infrastructure/cache/redis.constants';

@Injectable()
export class UserUseCase {
  constructor(
    private readonly userRepository: UserRepository,
    private readonly context: RequestContextService,
    private readonly redis: RedisService,
  ) {}

  async getCurrentUser() {
    const store = this.context.getStore();
    if (!store) {
      throw new Error('Request context is not available');
    }

    const userId = store.userId;
    const sessionId = store.sessionId;
    const tenants = store.tenantId;
    if (!userId || !sessionId) {
      throw new Error('User ID is not available in the request context');
    }
    if (!tenants) {
      throw new Error('Tenants name is not available in the request context');
    }

    // Fetch fresh user with latest roles & role permissions from DB
    const user = await this.userRepository.findById(userId, tenants);
    if (!user) {
      throw new Error(`User with ID ${userId} not found`);
    }

    // Cache the updated user in Redis session (without sensitive fields)
    const { passwordHash: _, ...sessionUser } = user as any;
    await this.redis.set(
      `${REDIS_KEYS.USER_SESSION}:${sessionId}`,
      { ...sessionUser, sessionId, lastActiveAt: new Date().toISOString() },
      REDIS_TTL.USER_SESSION,
    );

    return sessionUser;
  }
}
