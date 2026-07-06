import { RequestContextService } from '../../../common/request-context/request-context.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { FarmerRepository } from '../repository/farmer.repository';
import { Injectable } from '@nestjs/common';

@Injectable()
export class FarmerService {
  constructor(
    private readonly farmerRepository: FarmerRepository,
    private readonly context: RequestContextService,
    private readonly logger: LoggerService,
  ) {}

  async createFarmer(farmerDto: CreateFarmerDto) {
    this.logger.info('Creating a new farmer', { farmerDto });
    const tenantId = this.context.getStore().tenantId;
    Object.assign(farmerDto, { tenantId });
    return this.farmerRepository.createFarmer(farmerDto);
  }

  async createFarmersList(farmersDtos: CreateFarmerDto[]) {
    this.logger.info('Creating a list of farmers', { farmersDtos });
    const tenantId = this.context.getStore().tenantId;

    if (!tenantId) {
      throw new Error('Tenant ID is required to create farmers');
    }

    const farmersWithTenantId = farmersDtos.map((farmerDto) => ({
      ...farmerDto,
      tenantId,
    }));
    return await this.farmerRepository.createFarmersList(farmersWithTenantId);
  }

  async getAllFarmers() {
    this.logger.info('Fetching all farmers');
    return await this.farmerRepository.getAllFarmers();
  }

  async getAllFarmersWithPagination(page: number, limit: number) {
    this.logger.info(
      `Fetching farmers with pagination - Page: ${page}, Limit: ${limit}`,
    );
    return await this.farmerRepository.getAllFarmersWithPagination(
      page,
      limit
    );
  }

  async getFarmerById(id: string) {
    this.logger.info(`Fetching farmer with ID: ${id}`);
    return this.farmerRepository.getFarmerById(id);
  }

  async updateFarmer(id: string, updateFarmerDto: CreateFarmerDto) {
    this.logger.info(`Updating farmer with ID: ${id}`, { updateFarmerDto });
    return this.farmerRepository.updateFarmer(id, updateFarmerDto);
  }

  async deleteFarmer(id: string) {
    this.logger.info(`Deleting farmer with ID: ${id}`);
    return this.farmerRepository.deleteFarmer(id);
  }
}
