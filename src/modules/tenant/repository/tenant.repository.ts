import { Injectable } from '@nestjs/common';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import {
  tenants,
  tenantStatusEnum,
} from '../../../infrastructure/database/schema/tenant.schema';
import { and, eq } from 'drizzle-orm/sql/expressions/conditions';
import { TenantStatus } from '../../../common/enums/tenant.status.enum';
import { users } from '../../../infrastructure/database/schema/user.schema';

@Injectable()
export class TenantRepository {
  private readonly drizzle: Promise<any>;
  constructor(private readonly database: DrizzleService) {
    this.drizzle = this.database.getOrm();
  }

  async createTenant(dto: { name: string; slug: string }) {
    const [tenant] = await this.drizzle.then((orm) =>
      orm
        .insert(tenants)
        .values({ name: dto.name, slug: dto.slug })
        .returning(),
    );

    return tenant;
  }
  async findById(id: string | null) {
    if (!id) {
      return this.drizzle.then((orm) => orm.query.tenants.findMany());
    } else {
      return this.drizzle.then((orm) =>
        orm.query.tenants.findFirst({
          where: and(
            eq(tenants.id, id),
            eq(tenants.status, TenantStatus.ACTIVE),
          ),
        }),
      );
    }
  }

  async createTenantTx(tx: any, dto: any) {
    const [tenant] = await this.drizzle.then((orm) => orm.insert(tenants).values(dto).returning());
    return tenant;
  }
}
