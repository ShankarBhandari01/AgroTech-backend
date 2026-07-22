import { Module } from '@nestjs/common';
import { AdminDashboardController } from './controller/admin-dashboard.controller';
import { AdminDashboardService } from './service/admin-dashboard.service';
import { AdminDashboardStatsUseCase } from './usecase/admin-dashboard-stats.usecase';
import { AdminDashboardRepository } from './repository/admin-dashboard.repository';
import { DrizzleModule } from '../../infrastructure/database/drizzle.module';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DrizzleService } from '../../infrastructure/database/drizzle.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { AdminDashboardCropHealthUseCase } from './usecase/admin-dashboard-crop-heath.usecase';
import { AdminDashboardActiveAlertsUseCase } from './usecase/admin-dashboard-active-alerts.usecase';
import { AdminDashboardWeatherTodaysUseCase } from './usecase/admin-dashboard-weather-today.usecase';
import { AdminDashboardIntervationsUseCase } from './usecase/admin-dashboard-intervations.usecase';
import { TenantRepository } from '../tenant/repository/tenant.repository';
import { AuthModule } from '../auth/auth.module';

@Module({
  imports: [AuthModule],
  controllers: [AdminDashboardController],
  providers: [
    AdminDashboardIntervationsUseCase,
    AdminDashboardWeatherTodaysUseCase,
    AdminDashboardActiveAlertsUseCase,
    AdminDashboardCropHealthUseCase,
    AdminDashboardService,
    AdminDashboardStatsUseCase,
    AdminDashboardRepository,
    TenantRepository,
    LoggerService,
    DrizzleService,
    DbExecutorService,
  ],
  exports: [AdminDashboardRepository],
})
export class DashboardModule {}
