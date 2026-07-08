import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { tenants } from '../../../infrastructure/database/schemas/tenants/tenant.schema';
import { and, eq, sql } from 'drizzle-orm';
import { TenantStatus } from '../../../common/enums/tenant.status.enum';
import { TenantType } from '../dto/tenant.dto';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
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
}
