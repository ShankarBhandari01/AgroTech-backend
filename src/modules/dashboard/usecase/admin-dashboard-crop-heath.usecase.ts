import { Injectable } from '@nestjs/common';
import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';

@Injectable()
export class AdminDashboardCropHealthUseCase {
  constructor(private readonly repository: AdminDashboardRepository) {}
  async execute(): Promise<any> {
    return await this.repository.getDashboardCropHealth();
  }
}
