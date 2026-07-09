import { RegisterDto } from '../../../common/dto/register.dto';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RegisterUserUseCase } from '../../auth/use-cases/register-user.usecase';
import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { FarmerRepository } from '../repository/farmer.repository';
import { BadRequestException, Injectable } from '@nestjs/common';
import { FarmerUseCase } from '../useCases/farmer.usecase';

@Injectable()
export class FarmerService {
  constructor(
    private readonly farmerRepository: FarmerRepository,
    private readonly context: RequestContextService,
    private readonly logger: LoggerService,
    private readonly farmerUsecase: FarmerUseCase,
  ) {}

  async createFarmer(farmerDto: RegisterDto<CreateFarmerDto>) {
    this.logger.info('Creating a new farmer', { farmerDto });
    if (!farmerDto.userProfile) {
      throw new BadRequestException('Farmer profile data not present.');
    }
    return this.farmerUsecase.createFarmer(farmerDto);
  }

  async createFarmersList(farmersDtos: RegisterDto<CreateFarmerDto>[]) {
    this.logger.info('Creating a list of farmers', { farmersDtos });

    const hasInvalidProfile = farmersDtos.some(
      (dto) => dto.userProfile == null,
    );
    if (hasInvalidProfile) {
      throw new BadRequestException(
        'Farmer profile data is missing for one or more farmers.',
      );
    }
    
    return Promise.all(
      farmersDtos.map((dto) => this.farmerUsecase.createFarmer(dto)),
    );
  }

  async getAllFarmers() {
    this.logger.info('Fetching all farmers');
    return await this.farmerRepository.getAllFarmers();
  }

  async getAllFarmersWithPagination(page: number, limit: number) {
    this.logger.info(
      `Fetching farmers with pagination - Page: ${page}, Limit: ${limit}`,
    );
    return await this.farmerRepository.getAllFarmersWithPagination(page, limit);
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
