import { Injectable, UnauthorizedException } from '@nestjs/common';
import { TenantRepository } from './repository/tenant.repository';
import { slugify } from '../../common/utils/slugify.util';

@Injectable()
export class TenantService {
  constructor(private readonly tenantRepository: TenantRepository) {}

  async createTenant(tenantName: string) {
    try {
      // generate slug from tenant name
      const slug = slugify(tenantName);

      const tenant = await this.tenantRepository.createTenant({
        name: tenantName,
        slug: slug,
      });

      return tenant;
    } catch (error) {
      throw new UnauthorizedException('Failed to create tenant');
    }
  }

  async getTenantById(id: string | null) {
    try {
      const tenant = await this.tenantRepository.findById(id);
      console.log('Retrieved tenant:', tenant);
      if (!tenant) {
        throw new UnauthorizedException('Tenant not found');
      }
      return tenant;
    } catch (error) {
      throw new UnauthorizedException('Failed to retrieve tenant');
    }
  }
}
