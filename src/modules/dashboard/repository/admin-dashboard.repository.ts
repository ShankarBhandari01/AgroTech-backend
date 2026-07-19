import { Injectable } from '@nestjs/common';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import {
  extensionWorkers,
  cropHealth,
  dashboardStats,
  interventions,
  interventionTypeData,
  weatherData,
  alerts,
  alertTrendData,
} from '../../../shared/constants/data';
import { regions as regionsSchema } from '../../../infrastructure/database/schemas/regions/regions';

@Injectable()
export class AdminDashboardRepository {
  constructor(
    private readonly loggerService: LoggerService,
    private readonly dbService: DrizzleService,
    private readonly dbExecutor: DbExecutorService,
  ) {}
  // populating static data
  async getDashboardStatsReports() {
    return {
      dashboardStats,
      interventionTypeData,
      alertTrendData,
    };
  }
  async getDashboardCropHealth() {
    return cropHealth;
  }
  async getDashboardActiveAlerts() {
    return alerts;
  }
  async getWeatherToday() {
    return weatherData;
  }
  async getCurrentIntervations() {
    return interventions;
  }
  async getExtensionWorkers() {
    return extensionWorkers;
  }
  async getRegions() {
    return await this.dbService.db.select().from(regionsSchema);
  }
}
