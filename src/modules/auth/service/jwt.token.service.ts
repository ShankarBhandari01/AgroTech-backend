import { JwtService } from '@nestjs/jwt';
import { ConfigService } from '@nestjs/config';
import { Injectable } from '@nestjs/common';
import { JwtPayload } from '../../../common/types/jwt-payload.type';
import { JwtSigningOptions } from '../../../common/types/token.sign-option.type';

@Injectable()
export class JwtTokenService {
  constructor(
    private readonly jwtService: JwtService,
    private readonly config: ConfigService,
  ) {}

  async generateTokens(payload: JwtPayload) {
    const accessOptions =
      this.config.get<JwtSigningOptions>('jwt.accessToken')!;

    const refreshOptions =
      this.config.get<JwtSigningOptions>('jwt.refreshToken')!;

    const [accessToken, refreshToken] = await Promise.all([
      this.jwtService.signAsync(payload, accessOptions),
      this.jwtService.signAsync(payload, refreshOptions),
    ]);

    return {
      accessToken,
      refreshToken,
    };
  }

  async verifyAccessToken(token: string) {
    const tokenOptions = this.config.get<JwtSigningOptions>('jwt.accessToken')!;
    return this.jwtService.verifyAsync(token, {
      secret: tokenOptions.secret,
    });
  }

  async verifyRefreshToken(token: string) {
    const refreshOptions =
      this.config.get<JwtSigningOptions>('jwt.refreshToken')!;

    return this.jwtService.verifyAsync(token, {
      secret: refreshOptions.secret,
    });
  }
}
