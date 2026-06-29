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
import { roles } from '../../../infrastructure/database/schema/role.schema';
import { ConfigService } from '@nestjs/config';
import { JwtTokenService } from '../service/jwt.token.service';
import { Permission } from '../../../shared/constants/permissions.constants';
import { Exception } from 'bullmq';
import { permissions } from '../../../infrastructure/database/schema/permissions.schema';
import { PermissionDto } from '../../../common/dto/permission.dto';

@Injectable()
export class LoginUserUseCase {
  constructor(
    private readonly jwtTokenService: JwtTokenService,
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

    const permissions =
      user?.role?.rolePermissions?.map((rp: any) => rp.permission.name) ?? [];

    const payload = {
      sub: user.id,
      tenantId: user.tenantId,
      role: user.role?.name,
      permissions,
    };

    const tokens = await this.jwtTokenService.generateTokens(payload);

    await this.redis.set(
      `${REDIS_KEYS.REFRESH_TOKEN}:${user.id}`,
      tokens.refreshToken,
      REDIS_TTL.REFRESH_TOKEN,
    );

    const { passwordHash, roleId, tenantId, ...safeUser } = user;

    return {
      user: safeUser,
      ...tokens,
    };
  }
}
