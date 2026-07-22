import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { userActivityLogs } from '../../../infrastructure/database/schemas/users/activity-log.schema';
import { users } from '../../../infrastructure/database/schemas/users/user.schema';
import { eq, and, desc, count, like, SQL } from 'drizzle-orm';

@Injectable()
export class AuditLogRepository extends BaseRepository {
  constructor(
    readonly loggerService: LoggerService,
    readonly dbService: DrizzleService,
    readonly dbExecutor: DbExecutorService,
  ) {
    super(dbExecutor, dbService, loggerService);
  }

  async createLog(data: {
    userId?: string;
    tenantId: string;
    action: string;
    resource: string;
    featureKey?: string;
    resourceId?: string;
    details?: any;
    status?: string;
    ipAddress?: string;
    userAgent?: string;
  }) {
    return this.dbExecutor.execute(async () => {
      const [inserted] = await this.dbService.db
        .insert(userActivityLogs)
        .values({
          userId: data.userId || null,
          tenantId: data.tenantId,
          action: data.action,
          resource: data.resource,
          featureKey: data.featureKey || null,
          resourceId: data.resourceId || null,
          details: data.details || null,
          status: data.status || 'SUCCESS',
          ipAddress: data.ipAddress || null,
          userAgent: data.userAgent || null,
        })
        .returning();
      return inserted;
    });
  }

  async getAuditLogs(
    tenantId: string,
    params: {
      userId?: string;
      action?: string;
      resource?: string;
      page?: number;
      limit?: number;
    },
  ) {
    return this.dbExecutor.execute(async () => {
      const page = params.page || 1;
      const limit = params.limit || 15;
      const offset = (page - 1) * limit;

      const conditions: SQL[] = [eq(userActivityLogs.tenantId, tenantId)];

      if (params.userId) {
        conditions.push(eq(userActivityLogs.userId, params.userId));
      }
      if (params.action) {
        conditions.push(eq(userActivityLogs.action, params.action));
      }
      if (params.resource) {
        conditions.push(eq(userActivityLogs.resource, params.resource));
      }

      const whereClause = and(...conditions);

      const [totalCountResult] = await this.dbService.db
        .select({ total: count() })
        .from(userActivityLogs)
        .where(whereClause);

      const logs = await this.dbService.db
        .select({
          id: userActivityLogs.id,
          userId: userActivityLogs.userId,
          tenantId: userActivityLogs.tenantId,
          action: userActivityLogs.action,
          resource: userActivityLogs.resource,
          featureKey: userActivityLogs.featureKey,
          resourceId: userActivityLogs.resourceId,
          details: userActivityLogs.details,
          status: userActivityLogs.status,
          ipAddress: userActivityLogs.ipAddress,
          userAgent: userActivityLogs.userAgent,
          createdAt: userActivityLogs.createdAt,
          user: {
            id: users.id,
            firstName: users.firstName,
            lastName: users.lastName,
            email: users.email,
          },
        })
        .from(userActivityLogs)
        .leftJoin(users, eq(userActivityLogs.userId, users.id))
        .where(whereClause)
        .orderBy(desc(userActivityLogs.createdAt))
        .limit(limit)
        .offset(offset);

      const total = Number(totalCountResult?.total || 0);

      return {
        data: logs,
        pagination: {
          total,
          page,
          limit,
          totalPages: Math.ceil(total / limit) || 1,
        },
      };
    });
  }

  async getUserActivity(tenantId: string, userId: string, limit = 20) {
    return this.dbExecutor.execute(async () => {
      return this.dbService.db
        .select()
        .from(userActivityLogs)
        .where(
          and(
            eq(userActivityLogs.tenantId, tenantId),
            eq(userActivityLogs.userId, userId),
          ),
        )
        .orderBy(desc(userActivityLogs.createdAt))
        .limit(limit);
    });
  }
}
