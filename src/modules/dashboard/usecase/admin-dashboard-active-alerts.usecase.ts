import { Injectable } from '@nestjs/common';
import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';

@Injectable()
export class AdminDashboardActiveAlertsUseCase {
  constructor(private readonly repository: AdminDashboardRepository) {}
  async execute(): Promise<any> {
    const getAlerts = await this.repository.getDashboardActiveAlerts();
    return getAlerts;
  }
}
