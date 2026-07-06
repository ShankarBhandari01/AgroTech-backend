import { Controller, Get, Res, HttpStatus, HttpCode } from '@nestjs/common';
import { DashboardController } from '../interfaces/dashboard-controller.interface';
import type { FastifyReply } from 'fastify';
import { AdminDashboardService } from '../service/admin-dashboard.service';

@Controller('/admin-dashboard')
export class AdminDashboardController implements DashboardController {
  constructor(private readonly dashboardService: AdminDashboardService) {}

  @HttpCode(HttpStatus.OK)
  @Get('/getDashboardStatsReports')
  async getDashboardStatsReports() {
    const results = await this.dashboardService.getDashboardStatsReports();
    return {
      message: 'Reports generated successfully.',
      reports: results,
    };
  }

  @HttpCode(HttpStatus.OK)
  @Get('/getCropHealths')
  async getCropHealths() {
    const WeatherReports = await this.dashboardService.getDashboardCropHealth();
    return {
      message: 'Reports generated successfully.',
      reports: {
        cropHealth: WeatherReports,
      },
    };
  }

  @HttpCode(HttpStatus.OK)
  @Get('/getActiveAlerts')
  async getActiveAlerts() {
    const results = await this.dashboardService.getDashboardActiveAlerts();
    return {
      message: 'Reports generated successfully.',
      reports: {
        activeAlerts: results,
      },
    };
  }

  @Get('/getWeatherToday')
  @HttpCode(HttpStatus.OK)
  async getWeatherToday() {
    const results = await this.dashboardService.getDashboardWeatherToday();
    return {
      message: 'Reports generated successfully.',
      reports: {
        weather: results,
      },
    };
  }

  @Get('/getCurrentInterventionsData')
  @HttpCode(HttpStatus.OK)
  async getCurrentInterventionsData() {
    const results =
      await this.dashboardService.getDashboardCurrentIntervations();
    return {
      message: 'Reports generated successfully.',
      reports: {
        currentInterventions: results,
      },
    };
  }
}
