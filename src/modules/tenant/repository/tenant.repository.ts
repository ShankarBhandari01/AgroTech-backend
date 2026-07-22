import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { tenants } from '../../../infrastructure/database/schemas/tenants/tenant.schema';
import { and, eq, sql, or, ilike, count, desc } from 'drizzle-orm';
import { TenantStatus } from '../../../common/enums/tenant.status.enum';
import { TenantType } from '../dto/tenant.dto';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { tenantSettings } from '../../../infrastructure/database/schemas/tenants/tenant-settings.schema';
import { users } from '../../../infrastructure/database/schemas/users/user.schema';
import { roles } from '../../../infrastructure/database/schemas/roles/role.schema';
import { userActivityLogs } from '../../../infrastructure/database/schemas/users/activity-log.schema';

@Injectable()
export class TenantRepository extends BaseRepository {
  constructor(
    readonly dbExecutorService: DbExecutorService,
    readonly dbService: DrizzleService,
    readonly loggerService: LoggerService,
  ) {
    super(dbExecutorService, dbService, loggerService);
  }

  async createTenant(dto: { name: string; slug: string; type: TenantType }) {
    const [tenant] = await this.dbService.db
      .insert(tenants)
      .values(dto)
      .returning();
    return tenant;
  }
  async findById(id: string | null) {
    if (!id) {
      return this.dbService.db.query.tenants.findMany();
    } else {
      return this.dbService.db.query.tenants.findFirst({
        where: and(eq(tenants.id, id), eq(tenants.status, TenantStatus.ACTIVE)),
      });
    }
  }

  async createTenantTx(
    tx: any,
    dto: { name: string; slug: string; type: TenantType },
  ) {
    const [tenant] = await tx.insert(tenants).values(dto).returning();
    return tenant;
  }

  async findTenantsBySlug(slug: string) {
    return this.dbService.db.query.tenants.findFirst({
      where: and(
        eq(sql`LOWER(${tenants.slug})`, slug.trim().toLowerCase()),
        eq(tenants.status, TenantStatus.ACTIVE),
      ),
    });
  }

  async getTenantSettings(tenantId: string) {
    return this.dbExecutor.execute(async () => {
      let result = await this.dbService.db.query.tenantSettings.findFirst({
        where: eq(tenantSettings.tenantId, tenantId),
        with: {
          tenant: true,
        },
      });

      if (!result) {
        const tenant = await this.dbService.db.query.tenants.findFirst({
          where: eq(tenants.id, tenantId),
        });

        result = {
          tenantId,
          organizationName: tenant?.name,
          supportEmail: tenant?.name
            ? `support@${tenant?.slug}.com`
            : 'support@example.com',
          timezone: 'Africa/Lagos (UTC+01:00)',
          minRiskScore: 60,
          ndviDroughtThreshold: 0.35,
          rainfallDeficitThreshold: 15,
          pestPressureAlertLevel: 70,
          autoEscalateAfterHrs: 24,
          smsAlertsEnabled: false,
          emailDigestEnabled: false,
          criticalPushEnabled: false,
          weeklyReportEnabled: false,
          ccAlertEmails: '',
          require2Fa: false,
          sessionTimeoutMins: 30,
          auditLoggingEnabled: false,
          primarySatelliteProvider: 'Sentinel-2 (ESA) - Primary',
          icpacWeatherApiEnabled: false,
          iotSensorNetworkEnabled: false,
          koboCollectWebhookEnabled: false,
          tenant: tenant,
        } as any;
      }
      return result;
    });
  }

  async upsertTenantSettings(tenantId: string, data: any) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await this.dbService.db
        .insert(tenantSettings)
        .values({ tenantId, ...data })
        .onConflictDoUpdate({
          target: tenantSettings.tenantId,
          set: { ...data, updatedAt: new Date() },
        })
        .returning();
      return updated;
    });
  }

  async getAllTenants(
    page = 1,
    limit = 10,
    search?: string,
    status?: string,
    type?: string,
  ) {
    return this.dbExecutor.execute(async () => {
      const conditions: any[] = [];
      if (status) {
        conditions.push(eq(tenants.status, status as any));
      }
      if (type) {
        conditions.push(eq(tenants.type, type as any));
      }
      if (search) {
        const pattern = `%${search}%`;
        conditions.push(
          or(ilike(tenants.name, pattern), ilike(tenants.slug, pattern)),
        );
      }

      const offset = (page - 1) * limit;
      const whereClause = conditions.length > 0 ? and(...conditions) : undefined;

      const [rawTenants, totalResult] = await Promise.all([
        this.dbService.db.query.tenants.findMany({
          where: whereClause,
          orderBy: (t, { desc }) => [desc(t.createdAt)],
          limit,
          offset,
        }),
        this.dbService.db
          .select({ total: count() })
          .from(tenants)
          .where(whereClause),
      ]);

      const tenantIds = rawTenants.map((t) => t.id);
      const userCountsMap: Record<string, number> = {};

      if (tenantIds.length > 0) {
        const userCounts = await this.dbService.db
          .select({
            tenantId: users.tenantId,
            cnt: count(),
          })
          .from(users)
          .where(sql`${users.tenantId} IN ${tenantIds}`)
          .groupBy(users.tenantId);

        userCounts.forEach((uc) => {
          if (uc.tenantId) {
            userCountsMap[uc.tenantId] = Number(uc.cnt);
          }
        });
      }

      const data = rawTenants.map((t) => ({
        ...t,
        usersCount: userCountsMap[t.id] || 0,
      }));

      const total = Number(totalResult[0]?.total || 0);
      const totalPages = Math.ceil(total / limit);

      return {
        data,
        pagination: {
          page: Number(page),
          limit: Number(limit),
          total,
          totalPages,
          hasNextPage: Number(page) < totalPages,
          hasPreviousPage: Number(page) > 1,
        },
      };
    });
  }

  async getTenantManageById(id: string) {
    return this.dbExecutor.execute(async () => {
      const tenant = await this.dbService.db.query.tenants.findFirst({
        where: eq(tenants.id, id),
      });

      if (!tenant) return null;

      const [userCountRes] = await this.dbService.db
        .select({ cnt: count() })
        .from(users)
        .where(eq(users.tenantId, id));

      return {
        ...tenant,
        usersCount: Number(userCountRes?.cnt || 0),
      };
    });
  }

  async updateTenant(id: string, data: any) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await this.dbService.db
        .update(tenants)
        .set({ ...data, updatedAt: new Date() })
        .where(eq(tenants.id, id))
        .returning();
      return updated;
    });
  }

  async updateTenantStatus(id: string, status: string) {
    return this.dbExecutor.execute(async () => {
      const [updated] = await this.dbService.db
        .update(tenants)
        .set({ status: status as any, updatedAt: new Date() })
        .where(eq(tenants.id, id))
        .returning();
      return updated;
    });
  }

  async deleteTenant(id: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .delete(tenantSettings)
        .where(eq(tenantSettings.tenantId, id));

      await this.dbService.db
        .delete(userActivityLogs)
        .where(eq(userActivityLogs.tenantId, id));

      await this.dbService.db
        .delete(users)
        .where(eq(users.tenantId, id));

      await this.dbService.db
        .delete(roles)
        .where(eq(roles.tenantId, id));

      const [deleted] = await this.dbService.db
        .delete(tenants)
        .where(eq(tenants.id, id))
        .returning();
      return deleted;
    });
  }
}
