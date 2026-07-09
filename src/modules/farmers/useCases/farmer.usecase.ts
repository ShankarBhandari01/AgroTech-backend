import { RegisterDto } from '../../../common/dto/register.dto';
import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { FarmerRepository } from '../repository/farmer.repository';
import { Injectable } from '@nestjs/common';
import { RegisterUserUseCase } from '../../auth/use-cases/register-user.usecase';
@Injectable()
export class FarmerUseCase {
  constructor(
    private readonly registerUserUseCase: RegisterUserUseCase,
    private readonly farmerRepository: FarmerRepository,
  ) {}

  async createFarmer(farmerData: RegisterDto<CreateFarmerDto>) {
    const farmer = await this.registerUserUseCase.execute(farmerData);
    return farmer;
  }

  async getFarmerById(farmerId: string) {
    return this.farmerRepository.getFarmerById(farmerId);
  }

  async updateFarmer(farmerId: string, updateData: CreateFarmerDto) {
    return this.farmerRepository.updateFarmer(farmerId, updateData);
  }

  async deleteFarmer(farmerId: string) {
    return this.farmerRepository.deleteFarmer(farmerId);
  }
}
