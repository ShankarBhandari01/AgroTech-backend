import { Injectable, UnauthorizedException } from '@nestjs/common';
import { TenantRepository } from './repository/tenant.repository';
import { slugify } from '../../common/utils/slugify.util';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { RegisterTenantDto } from './dto/tenant.dto';
import { TenantUsecase } from './tenantUsecase/tenant-usecase';
import { BaseService } from '../../shared/base/base.service';

@Injectable()
export class TenantService {
  constructor(
    private readonly tenantRepository: TenantRepository,
    private readonly logger: LoggerService,
    private readonly usecase: TenantUsecase,
  ) {}

  async createTenant(tenant: RegisterTenantDto) {
    return await this.usecase.execute(tenant);
  }

  async getTenantById(id: string | null) {
    try {
      const tenant = await this.tenantRepository.findById(id);
      this.logger.info('Retrieved tenant:', tenant);
      if (!tenant) {
        throw new UnauthorizedException('Tenant not found');
      }
      return tenant;
    } catch (error) {
      this.logger.error('Failed to retrieve tenant:', error);
      throw new UnauthorizedException('Failed to retrieve tenant');
    }
  }
  async findTenantsBySlug(slug: string) {
    return await this.findTenantsBySlug(slug);
  }

  async getTenantSettings(tenantId: string) {
    return await this.tenantRepository.getTenantSettings(tenantId);
  }

  async upsertTenantSettings(tenantId: string, data: any) {
    return await this.tenantRepository.upsertTenantSettings(tenantId, data);
  }
}
