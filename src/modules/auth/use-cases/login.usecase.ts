import { Injectable } from '@nestjs/common';
import { UserRepository } from '../repository/user.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { JwtService } from '@nestjs/jwt';
import {
  REDIS_KEYS,
  REDIS_TTL,
} from '../../../infrastructure/cache/redis.constants';
import { InvalidCredentialsException } from '../../../common/custom exceptions/InvalidCredentialsException';

@Injectable()
export class LoginUserUseCase {
  constructor(
    private readonly redis: RedisService,
    private readonly users: UserRepository,
    private readonly jwtService: JwtService,
    private readonly passwordService: PasswordService,
    private readonly logger: LoggerService,
  ) {}

  async execute(email: string, password: string) {
    const user = await this.users.findByEmail(email);

    if (!user) {
      throw new InvalidCredentialsException();
    }

    const passwordValid = await this.passwordService.compare(
      password,
      user.passwordHash,
    );

    if (!passwordValid) {
      throw new InvalidCredentialsException();
    }

    const payload = {
      sub: user.id,
      tenantId: user.tenantId,
      roleId: user.roleId,
    };

    const accessToken = await this.jwtService.signAsync(payload, {
      expiresIn: '15m',
    });

    const refreshToken = await this.jwtService.signAsync(payload, {
      expiresIn: '7d',
    });
    
    // Store refresh token in Redis with TTL
    await this.redis.set(
      `${REDIS_KEYS.REFRESH_TOKEN}:${user.id}`,
      refreshToken,
      REDIS_TTL.REFRESH_TOKEN,
    );

    return {
      accessToken,
      refreshToken,
      user: {
        id: user.id,
        email: user.email,
        roleId: user.roleId,
      },
    };
  }
}
