import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { userSessions } from '../../../infrastructure/database/schemas/users/session.schema';
import { eq, and, gt } from 'drizzle-orm';

@Injectable()
export class SessionRepository extends BaseRepository {
  constructor(
    readonly loggerService: LoggerService,
    readonly dbService: DrizzleService,
    readonly dbExecutor: DbExecutorService,
  ) {
    super(dbExecutor, dbService, loggerService);
  }

  async createSession(data: {
    id?: string;
    userId: string;
    tenantId: string;
    ipAddress?: string;
    userAgent?: string;
    expiresAt: Date;
  }) {
    return this.dbExecutor.execute(async () => {
      const [inserted] = await this.dbService.db
        .insert(userSessions)
        .values({
          id: data.id,
          userId: data.userId,
          tenantId: data.tenantId,
          ipAddress: data.ipAddress || null,
          userAgent: data.userAgent || null,
          expiresAt: data.expiresAt,
          isRevoked: false,
          lastActiveAt: new Date(),
        })
        .returning();
      return inserted;
    });
  }

  async findSessionById(sessionId: string) {
    return this.dbExecutor.execute(async () => {
      const [session] = await this.dbService.db
        .select()
        .from(userSessions)
        .where(
          and(
            eq(userSessions.id, sessionId),
            eq(userSessions.isRevoked, false),
            gt(userSessions.expiresAt, new Date()),
          ),
        );
      return session || null;
    });
  }

  async findUserSessions(userId: string) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db
        .select()
        .from(userSessions)
        .where(
          and(
            eq(userSessions.userId, userId),
            eq(userSessions.isRevoked, false),
            gt(userSessions.expiresAt, new Date()),
          ),
        );
    });
  }

  async findActiveSessions() {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db
        .select()
        .from(userSessions)
        .where(
          and(
            eq(userSessions.isRevoked, false),
            gt(userSessions.expiresAt, new Date()),
          ),
        );
    });
  }

  async updateLastActive(sessionId: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .update(userSessions)
        .set({ lastActiveAt: new Date(), updatedAt: new Date() })
        .where(eq(userSessions.id, sessionId));
    });
  }

  async revokeSession(sessionId: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .update(userSessions)
        .set({ isRevoked: true, updatedAt: new Date() })
        .where(eq(userSessions.id, sessionId));
    });
  }

  async revokeUserSessions(userId: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .update(userSessions)
        .set({ isRevoked: true, updatedAt: new Date() })
        .where(eq(userSessions.userId, userId));
    });
  }
}
