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

      if (!userId) {
        throw new UnauthorizedException('Invalid refresh token');
      }

      // 2. Check if the refresh token matches the one in Redis
      const cachedToken = await this.redis.get<string>(
        `${REDIS_KEYS.REFRESH_TOKEN}:${userId}`,
      );

      if (!cachedToken || cachedToken !== refreshToken) {
        throw new UnauthorizedException('Refresh token is invalid or has been revoked');
      }

      // 3. Generate new tokens
      const payload = {
        sub: userId,
        tenantId: decoded.tenantId,
        roles: decoded.roles,
      };

      const tokens = await this.jwtTokenService.generateTokens(payload);

      // 4. Update the refresh token in Redis
      await this.redis.set(
        `${REDIS_KEYS.REFRESH_TOKEN}:${userId}`,
        tokens.refreshToken,
        REDIS_TTL.REFRESH_TOKEN,
      );

      this.logger.info(`Tokens refreshed successfully for user ${userId}`);
      
      return tokens;
    } catch (error) {
      this.logger.error('Failed to refresh token', error);
      throw new UnauthorizedException('Invalid refresh token');
    }
  }
}
