import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { FarmerRepository } from '../repository/farmer.repository';
import { Injectable } from '@nestjs/common';
@Injectable()
export class FarmerUseCase {
  constructor(private readonly farmerRepository: FarmerRepository) {}

  async createFarmer(farmerData: CreateFarmerDto) {
    return this.farmerRepository.createFarmer(farmerData);
  }

  async getFarmerById(farmerId: string) {
    return this.farmerRepository.getFarmerById(farmerId);
  }

  async updateFarmer(
    farmerId: string,
    updateData: CreateFarmerDto,
  ) {
    return this.farmerRepository.updateFarmer(farmerId, updateData);
  }

  async deleteFarmer(farmerId: string){
    return this.farmerRepository.deleteFarmer(farmerId);
  }
}
