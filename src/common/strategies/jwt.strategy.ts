import { Injectable, UnauthorizedException } from '@nestjs/common';
import { PassportStrategy } from '@nestjs/passport';
import { ConfigService } from '@nestjs/config';
import { ExtractJwt, Strategy } from 'passport-jwt';
import { JwtPayload } from '../types/jwt-payload.type';
import { RedisService } from '../../infrastructure/cache/redis.service';
import { REDIS_KEYS, REDIS_TTL } from '../../infrastructure/cache/redis.constants';

@Injectable()
export class JwtStrategy extends PassportStrategy(Strategy) {
  constructor(
    configService: ConfigService,
    private readonly redis: RedisService,
  ) {
    super({
      jwtFromRequest: ExtractJwt.fromExtractors([
        ExtractJwt.fromAuthHeaderAsBearerToken(),
        (req) => req?.cookies?.accessToken || null,
      ]),
      secretOrKey: configService.getOrThrow<string>('jwt.accessToken.secret'),
    });
  }

  async validate(payload: JwtPayload) {
    if (!payload?.sessionId) {
      throw new UnauthorizedException('Missing or invalid token');
    }

    const sessionKey = `${REDIS_KEYS.USER_SESSION}:${payload.sessionId}`;
    const session = await this.redis.get<any>(sessionKey);
    if (!session || session.id !== payload.sub) {
      throw new UnauthorizedException('Session has ended');
    }

    await this.redis.set(
      sessionKey,
      { ...session, lastActiveAt: new Date().toISOString() },
      REDIS_TTL.USER_SESSION,
    );

    // The JWT no longer carries the heavy roles/permissions tree. Resolve it
    // server-side from the cached session so downstream guards keep working.
    const roles = session.roles ?? [];

    return {
      userId: payload.sub,
      roles,
      roleNames: payload.roleNames ?? [],
      tenantId: payload.tenantId,
      sessionId: payload.sessionId,
    };
  }
}
