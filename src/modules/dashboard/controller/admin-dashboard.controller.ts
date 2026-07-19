import { Controller, Get, Delete, Param, Res, HttpStatus, HttpCode, UseGuards } from '@nestjs/common';
import { DashboardController } from '../interfaces/dashboard-controller.interface';
import type { FastifyReply } from 'fastify';
import { AdminDashboardService } from '../service/admin-dashboard.service';
import { JwtAuthGuard } from '../../../common/guards/auth.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';

@UseGuards(JwtAuthGuard, RolesGuard)
@Controller('/admin-dashboard')
export class AdminDashboardController implements DashboardController {
  constructor(private readonly dashboardService: AdminDashboardService) {}

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @HttpCode(HttpStatus.OK)
  @Get('/getDashboardStatsReports')
  async getDashboardStatsReports() {
    const results = await this.dashboardService.getDashboardStatsReports();
    return {
      message: 'Reports generated successfully.',
      reports: results,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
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

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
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

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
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

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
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

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/getRegions')
  @HttpCode(HttpStatus.OK)
  async getRegions() {
    const results = await this.dashboardService.getRegions();
    return {
      message: 'Regions fetched successfully.',
      data: results,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/sessions')
  @HttpCode(HttpStatus.OK)
  async getActiveSessions() {
    const sessions = await this.dashboardService.getActiveSessions();
    return {
      message: 'Active sessions retrieved successfully.',
      data: sessions,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Delete('/sessions/:userId')
  @HttpCode(HttpStatus.OK)
  async revokeSession(@Param('userId') userId: string) {
    await this.dashboardService.revokeSession(userId);
    return {
      message: 'Session revoked successfully.',
    };
  }
}
