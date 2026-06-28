import { Controller, Get, Res, HttpStatus, HttpCode } from '@nestjs/common';
import { DashboardController } from '../interfaces/dashboard-controller.interface';
import type { FastifyReply } from 'fastify';
import { AdminDashboardService } from '../service/admin-dashboard.service';

@Controller('/admin-dashboard')
export class AdminDashboardController implements DashboardController {
  constructor(private readonly dashboardService: AdminDashboardService) {}

  @HttpCode(HttpStatus.OK)
  @Get('/getDashboardStatsReports')
  async getDashboardStatsReports(
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const results = await this.dashboardService.getDashboardStatsReports();
    response.send({
      message: 'Reports generated successfully.',
      reports: results,
    });
  }

  @HttpCode(HttpStatus.OK)
  @Get('/getCropHealths')
  async getCropHealths(@Res({ passthrough: true }) response: FastifyReply) {
    const WeatherReports = await this.dashboardService.getDashboardCropHealth();
    response.send({
      message: 'Reports generated successfully.',
      reports: {
        cropHealth: WeatherReports,
      },
    });
  }

  @HttpCode(HttpStatus.OK)
  @Get('/getActiveAlerts')
  async getActiveAlerts(@Res({ passthrough: true }) response: FastifyReply) {
    const results = await this.dashboardService.getDashboardActiveAlerts();
    response.send({
      message: 'Reports generated successfully.',
      reports: {
        activeAlerts: results,
      },
    });
  }

  @Get('/getWeatherToday')
  @HttpCode(HttpStatus.OK)
  async getWeatherToday(@Res({ passthrough: true }) response: FastifyReply) {
    const results = await this.dashboardService.getDashboardWeatherToday();
    response.send({
      message: 'Reports generated successfully.',
      reports: {
        weather: results,
      },
    });
  }

  @Get('/getCurrentInterventionsData')
  @HttpCode(HttpStatus.OK)
  async getCurrentInterventionsData(
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const results =
      await this.dashboardService.getDashboardCurrentIntervations();
    response.send({
      message: 'Reports generated successfully.',
      reports: {
        currentInterventions: results,
      },
    });
  }
}
