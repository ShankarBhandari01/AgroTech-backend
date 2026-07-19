import { Injectable, NotFoundException } from '@nestjs/common';
import { UserRepository } from '../repository/user.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import {
  REDIS_KEYS,
  REDIS_TTL,
} from '../../../infrastructure/cache/redis.constants';
import { InvalidCredentialsException } from '../../../common/custom exceptions/InvalidCredentialsException';
import { JwtTokenService } from '../service/jwt.token.service';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { TenantRepository } from '../../tenant/repository/tenant.repository';

@Injectable()
export class LoginUserUseCase {
  constructor(
    private readonly tenantsRepository: TenantRepository,
    private readonly jwtTokenService: JwtTokenService,
    private readonly redis: RedisService,
    private readonly userRepository: UserRepository,
    private readonly passwordService: PasswordService,
    private readonly logger: LoggerService,
    private readonly ctx: RequestContextService,
  ) {}

  async execute(email: string, password: string) {
    const slug = this.ctx.getStore().tenantSlug;
    this.logger.info(
      `Attempting to log in user with email: ${email} and Slug: ${slug}`,
    );

    if (!slug || slug == 'undefined') {
      throw new NotFoundException('tenant name not found');
    }
    const tenant = await this.tenantsRepository.findTenantsBySlug(slug);
    const user = await this.userRepository.findByEmail(
      email.toLocaleLowerCase(),
      tenant.id,
    );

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
      roles: user.roles,
    };

    const tokens = await this.jwtTokenService.generateTokens(payload);

    await this.redis.set(
      `${REDIS_KEYS.REFRESH_TOKEN}:${user.id}`,
      tokens.refreshToken,
      REDIS_TTL.REFRESH_TOKEN,
    );

    // Cache the user session to avoid hitting the DB for getCurrentUser
    await this.redis.set(
      `${REDIS_KEYS.USER_SESSION}:${user.id}`,
      user,
      REDIS_TTL.USER_SESSION,
    );

    this.logger.info(`User ${user.email} logged in successfully`);
    return tokens;
  }
}
