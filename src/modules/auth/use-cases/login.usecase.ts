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
import { SessionRepository } from '../repository/session.repository';
import { AuditLogService } from '../../audit/service/audit-log.service';
import { randomUUID } from 'node:crypto';

@Injectable()
export class LoginUserUseCase {
  constructor(
    private readonly tenantsRepository: TenantRepository,
    private readonly jwtTokenService: JwtTokenService,
    private readonly redis: RedisService,
    private readonly userRepository: UserRepository,
    private readonly sessionRepository: SessionRepository,
    private readonly auditLogService: AuditLogService,
    private readonly passwordService: PasswordService,
    private readonly logger: LoggerService,
    private readonly ctx: RequestContextService,
  ) {}

  async execute(email: string, password: string, meta?: { userAgent: string; ipAddress: string }) {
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

    const sessionId = randomUUID();
    // Keep the JWT small: embed only role NAMES, not the full permissions tree.
    const roleNames = (user.roles || [])
      .map((r: any) => r.role?.name)
      .filter(Boolean);
    const payload = {
      sub: user.id,
      tenantId: user.tenantId,
      roleNames,
      sessionId,
    };

    const tokens = await this.jwtTokenService.generateTokens(payload);

    await this.redis.set(
      `${REDIS_KEYS.REFRESH_TOKEN}:${sessionId}`,
      tokens.refreshToken,
      REDIS_TTL.REFRESH_TOKEN,
    );

    // Cache the user session (without sensitive fields) to avoid hitting the DB for getCurrentUser
    const { passwordHash: _, ...sessionUser } = user as any;
    await this.redis.set(
      `${REDIS_KEYS.USER_SESSION}:${sessionId}`,
      {
        ...sessionUser,
        sessionId,
        userAgent: meta?.userAgent || 'Unknown Device',
        ipAddress: meta?.ipAddress || 'Unknown IP',
        lastActiveAt: new Date().toISOString(),
      },
      REDIS_TTL.USER_SESSION,
    );

    // Persist durable session in PostgreSQL
    const expiresAt = new Date(Date.now() + REDIS_TTL.USER_SESSION * 1000);
    try {
      await this.sessionRepository.createSession({
        id: sessionId,
        userId: user.id,
        tenantId: user.tenantId,
        ipAddress: meta?.ipAddress,
        userAgent: meta?.userAgent,
        expiresAt,
      });
    } catch (err) {
      this.logger.error(`Failed to persist user session in PostgreSQL: ${err}`);
    }

    // Add session to user's set of active sessions in Redis
    await this.redis.getClient().sAdd(`${REDIS_KEYS.USER_SESSIONS_SET}:${user.id}`, sessionId);

    // Record audit log for USER_LOGIN
    try {
      await this.auditLogService.log({
        userId: user.id,
        tenantId: user.tenantId,
        action: 'USER_LOGIN',
        resource: 'auth',
        featureKey: 'user-login',
        ipAddress: meta?.ipAddress,
        userAgent: meta?.userAgent,
      });
    } catch (err) {
      // Audit log best effort
    }

    this.logger.info(`User ${user.email} logged in successfully`);
    return tokens;
  }
}
