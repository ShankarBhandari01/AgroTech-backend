import { Injectable } from '@nestjs/common';
import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';

@Injectable()
export class AdminDashboardStatsUseCase {
  constructor(private readonly repository: AdminDashboardRepository) {}

  async execute(): Promise<any> {
    const getReports = await this.repository.getDashboardStatsReports();
  
    return getReports;
  }
}
