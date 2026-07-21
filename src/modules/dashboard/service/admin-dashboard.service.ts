import { Injectable } from '@nestjs/common';
import { AdminDashboardStatsUseCase } from '../usecase/admin-dashboard-stats.usecase';
import { Trace } from '../../../common/decorators/trace.decorator';
import { AdminDashboardCropHealthUseCase } from '../usecase/admin-dashboard-crop-heath.usecase';
import { AdminDashboardActiveAlertsUseCase } from '../usecase/admin-dashboard-active-alerts.usecase';
import { AdminDashboardWeatherTodaysUseCase } from '../usecase/admin-dashboard-weather-today.usecase';
import { AdminDashboardIntervationsUseCase } from '../usecase/admin-dashboard-intervations.usecase';

import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';

import { AdminDashboardRepository } from '../repository/admin-dashboard.repository';



@Injectable()
export class AdminDashboardService {
  constructor(
    private readonly statsUsecase: AdminDashboardStatsUseCase,
    private readonly cropHealthUsecase: AdminDashboardCropHealthUseCase,
    private readonly activeAlertsUsecase: AdminDashboardActiveAlertsUseCase,
    private readonly weatherdataUsecase: AdminDashboardWeatherTodaysUseCase,
    private readonly intervationUsecase: AdminDashboardIntervationsUseCase,
    private readonly redisService: RedisService,
    private readonly adminRepository: AdminDashboardRepository,

  ) {}



  @Trace('AdminDashboardService.getDashboardStatsReports')
  async getDashboardStatsReports() {
    const reports = await this.statsUsecase.execute();
    return reports;
  }
  @Trace('AdminDashboardService.getDashboardCropHealth')
  async getDashboardCropHealth() {
    return await this.cropHealthUsecase.execute();
  }
  @Trace('AdminDashboardService.getDashboardActiveAlerts')
  async getDashboardActiveAlerts() {
    return await this.activeAlertsUsecase.execute();
  }
  @Trace('AdminDashboardService.getDashboardWeatherToday')
  async getDashboardWeatherToday() {
    return await this.weatherdataUsecase.execute();
  }

  @Trace('AdminDashboardService.getDashboardCurrentIntervations')
  async getDashboardCurrentIntervations() {
    return await this.intervationUsecase.execute();
  }

  @Trace('AdminDashboardService.getRegions')
  async getRegions() {
    return await this.adminRepository.getRegions();
  }

  @Trace('AdminDashboardService.getTenants')
  async getTenants() {
    return await this.adminRepository.getTenants();
  }
}
