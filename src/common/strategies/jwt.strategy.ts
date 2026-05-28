import { Injectable } from '@nestjs/common';
import { PassportStrategy } from '@nestjs/passport';
import { ConfigService } from '@nestjs/config';
import { ExtractJwt, Strategy } from 'passport-jwt';

@Injectable()
export class JwtStrategy extends PassportStrategy(Strategy) {
  constructor(configService: ConfigService) {
    const secret = configService.getOrThrow<string>('jwt.secret');

    if (!secret) {
      throw new Error('jwt secret must be defined');
    }

    super({
      jwtFromRequest: ExtractJwt.fromExtractors([
        (req) => req.cookies?.accessToken,
      ]),
      secretOrKey: secret,
    });
  }

  async validate(payload: any) {
    return {
      userId: payload.sub,
      role: payload.role,
      tenantId: payload.tenantId,
    };
  }
}
