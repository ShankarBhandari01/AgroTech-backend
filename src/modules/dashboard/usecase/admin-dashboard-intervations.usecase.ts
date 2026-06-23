import { Injectable } from '@nestjs/common';
import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';

@Injectable()
export class AdminDashboardIntervationsUseCase {
  constructor(private readonly repository: AdminDashboardRepository) {}

  async execute() {
    return await this.repository.getCurrentIntervations();
  }
}
