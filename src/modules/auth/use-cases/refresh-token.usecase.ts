import { Injectable, UnauthorizedException } from '@nestjs/common';
import { JwtTokenService } from '../service/jwt.token.service';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS, REDIS_TTL } from '../../../infrastructure/cache/redis.constants';
import { LoggerService } from '../../../infrastructure/logger/logger.service';

@Injectable()
export class RefreshTokenUseCase {
  constructor(
    private readonly jwtTokenService: JwtTokenService,
    private readonly redis: RedisService,
    private readonly logger: LoggerService,
  ) {}

  async execute(refreshToken: string) {
    try {
      // 1. Verify the refresh token is valid (not expired, signature matches)
      const decoded = await this.jwtTokenService.verifyRefreshToken(refreshToken);
      const userId = decoded.sub;
      const sessionId = decoded.sessionId;

      if (!userId || !sessionId) {
        throw new UnauthorizedException('Invalid refresh token');
      }

      const sessionKey = `${REDIS_KEYS.USER_SESSION}:${sessionId}`;
      const session = await this.redis.get<any>(sessionKey);
      if (!session || session.id !== userId) {
        throw new UnauthorizedException('Session has ended');
      }

      // 2. Check if the refresh token matches the one in Redis (with 30s grace period support)
      const cachedToken = await this.redis.get<string>(
        `${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}`,
      );

      let isTokenValid = cachedToken && cachedToken === refreshToken;

      if (!isTokenValid) {
        const previousToken = await this.redis.get<string>(
          `${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}:previous`,
        );
        if (previousToken && previousToken === refreshToken) {
          isTokenValid = true;
          this.logger.warn(`Accepted previous refresh token during 30s grace period for session ${sessionId}`);
        }
      }

      if (!isTokenValid) {
        throw new UnauthorizedException('Refresh token is invalid or has been revoked');
      }

      // 3. Generate new tokens (keep only lightweight role names in the JWT)
      const payload = {
        sub: userId,
        tenantId: decoded.tenantId,
        roleNames: decoded.roleNames ?? [],
        sessionId,
      };

      const tokens = await this.jwtTokenService.generateTokens(payload);

      // Store the old token as previous for a 30s grace period (for network aborts/retries)
      if (cachedToken) {
        await this.redis.set(
          `${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}:previous`,
          cachedToken,
          30, // 30 seconds TTL
        );
      }

      // 4. Update the refresh token in Redis
      await this.redis.set(
        `${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}`,
        tokens.refreshToken,
        REDIS_TTL.REFRESH_TOKEN,
      );

      await this.redis.set(
        sessionKey,
        { ...session, lastActiveAt: new Date().toISOString() },
        REDIS_TTL.USER_SESSION,
      );

      this.logger.info(`Tokens refreshed successfully for user ${userId}`);
      
      return tokens;
    } catch (error) {
      this.logger.error('Failed to refresh token', error);
      throw new UnauthorizedException('Invalid refresh token');
    }
  }
}
