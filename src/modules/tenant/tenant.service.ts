import { Injectable, UnauthorizedException } from '@nestjs/common';
import { TenantRepository } from './repository/tenant.repository';
import { slugify } from '../../common/utils/slugify.util';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Injectable()
export class TenantService {
  constructor(
    private readonly tenantRepository: TenantRepository,
    private readonly logger: LoggerService,
  ) {}

  async createTenant(tenantName: string) {
    try {
      // generate slug from tenant name
      const slug = slugify(tenantName);

      const tenant = await this.tenantRepository.createTenant({
        name: tenantName,
        slug: slug,
      });

      this.logger.info('Tenant created:', tenant);
      return tenant;
    } catch (error) {
      this.logger.error('Failed to create tenant:', error);
      throw new UnauthorizedException('Failed to create tenant');
    }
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
}
