import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { tenants } from '../../../infrastructure/database/schemas/tenants/tenant.schema';
import { and, eq, sql } from 'drizzle-orm';
import { TenantStatus } from '../../../common/enums/tenant.status.enum';
import { TenantType } from '../dto/tenant.dto';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { tenantSettings } from '../../../infrastructure/database/schemas/tenants/tenant-settings.schema';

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
}
