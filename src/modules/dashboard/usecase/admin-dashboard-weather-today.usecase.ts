import { Injectable } from '@nestjs/common';
import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';
@Injectable()
export class AdminDashboardWeatherTodaysUseCase {
  constructor(private readonly repository: AdminDashboardRepository) {}

  async execute() {
    return await this.repository.getWeatherToday();
  }
}
