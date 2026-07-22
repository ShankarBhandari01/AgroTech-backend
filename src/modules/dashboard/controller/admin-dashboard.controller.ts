import {
  Controller,
  Get,
  Post,
  Patch,
  Delete,
  Param,
  Body,
  Query,
  Res,
  HttpStatus,
  HttpCode,
  UseGuards,
  NotFoundException,
} from '@nestjs/common';
import { DashboardController } from '../interfaces/dashboard-controller.interface';
import { AdminDashboardService } from '../service/admin-dashboard.service';
import { JwtAuthGuard } from '../../../common/guards/auth.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';
import { AuditLogService } from '../../audit/service/audit-log.service';
import { CreateTenantDto, UpdateTenantDto, UpdateTenantStatusDto } from '../../tenant/dto/tenant-management.dto';

@UseGuards(JwtAuthGuard, RolesGuard)
@Controller('/admin-dashboard')
export class AdminDashboardController implements DashboardController {
  constructor(
    private readonly dashboardService: AdminDashboardService,
    private readonly auditLogService: AuditLogService,
  ) {}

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
  @Get('/tenants')
  @HttpCode(HttpStatus.OK)
  async getTenants() {
    const results = await this.dashboardService.getTenants();
    return {
      message: 'Tenants fetched successfully.',
      data: results,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/specialties')
  @HttpCode(HttpStatus.OK)
  async getSpecialties() {
    const results = await this.dashboardService.getSpecialties();
    return {
      message: 'Specialties fetched successfully.',
      data: results,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/crops')
  @HttpCode(HttpStatus.OK)
  async getCrops() {
    const results = await this.dashboardService.getCrops();
    return {
      message: 'Crops fetched successfully.',
      data: results,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/audit-logs')
  @HttpCode(HttpStatus.OK)
  async getAuditLogs(
    @Query('page') page?: string,
    @Query('limit') limit?: string,
    @Query('userId') userId?: string,
    @Query('action') action?: string,
    @Query('resource') resource?: string,
  ) {
    const result = await this.auditLogService.getAuditLogs({
      page: page ? parseInt(page, 10) : 1,
      limit: limit ? parseInt(limit, 10) : 15,
      userId,
      action,
      resource,
    });
    return {
      message: 'Audit logs fetched successfully.',
      ...result,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN)
  @Get('/users/:userId/activity')
  @HttpCode(HttpStatus.OK)
  async getUserActivity(
    @Param('userId') userId: string,
    @Query('limit') limit?: string,
  ) {
    const data = await this.auditLogService.getUserActivity(
      userId,
      limit ? parseInt(limit, 10) : 20,
    );
    return {
      message: 'User activity logs fetched successfully.',
      data,
    };
  }

  // --- SUPER_ADMIN Tenant Management ---

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/tenants-manage')
  @HttpCode(HttpStatus.OK)
  async getTenantsManage(
    @Query('page') page?: string,
    @Query('limit') limit?: string,
    @Query('search') search?: string,
    @Query('status') status?: string,
    @Query('type') type?: string,
  ) {
    const pageNum = page ? parseInt(page, 10) : 1;
    const limitNum = limit ? parseInt(limit, 10) : 10;
    const result = await this.dashboardService.getTenantsManage(
      pageNum,
      limitNum,
      search,
      status,
      type,
    );
    return {
      message: 'Tenants fetched successfully.',
      ...result,
    };
  }

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/tenants-manage/:id')
  @HttpCode(HttpStatus.OK)
  async getTenantManageById(@Param('id') id: string) {
    const tenant = await this.dashboardService.getTenantManageById(id);
    if (!tenant) {
      throw new NotFoundException('Tenant not found.');
    }
    return {
      message: 'Tenant details fetched successfully.',
      data: tenant,
    };
  }

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Post('/tenants-manage')
  @HttpCode(HttpStatus.CREATED)
  async createTenantManage(@Body() dto: CreateTenantDto) {
    const tenant = await this.dashboardService.createTenantManage(dto);
    return {
      message: 'Tenant created successfully.',
      data: tenant,
    };
  }

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Patch('/tenants-manage/:id')
  @HttpCode(HttpStatus.OK)
  async updateTenantManage(
    @Param('id') id: string,
    @Body() dto: UpdateTenantDto,
  ) {
    const tenant = await this.dashboardService.updateTenantManage(id, dto);
    return {
      message: 'Tenant updated successfully.',
      data: tenant,
    };
  }

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Patch('/tenants-manage/:id/status')
  @HttpCode(HttpStatus.OK)
  async updateTenantManageStatus(
    @Param('id') id: string,
    @Body() dto: UpdateTenantStatusDto,
  ) {
    const tenant = await this.dashboardService.updateTenantManageStatus(
      id,
      dto.status,
    );
    return {
      message: `Tenant status updated to ${dto.status}.`,
      data: tenant,
    };
  }

  @Roles(RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Delete('/tenants-manage/:id')
  @HttpCode(HttpStatus.OK)
  async deleteTenantManage(@Param('id') id: string) {
    await this.dashboardService.deleteTenantManage(id);
    return {
      message: 'Tenant deleted successfully.',
    };
  }

  // --- Reports & Analytics ---

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/reports/summary')
  @HttpCode(HttpStatus.OK)
  async getReportSummary() {
    const data = await this.dashboardService.getReportSummary();
    return {
      message: 'Report summary fetched successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/reports/interventions')
  @HttpCode(HttpStatus.OK)
  async getInterventionsReport() {
    const data = await this.dashboardService.getInterventionsReport();
    return {
      message: 'Intervention report logs fetched successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/reports/extension-workers')
  @HttpCode(HttpStatus.OK)
  async getExtensionWorkersReport() {
    const data = await this.dashboardService.getExtensionWorkersReport();
    return {
      message: 'Extension worker report directory fetched successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Post('/reports/export')
  @HttpCode(HttpStatus.OK)
  async exportReport(@Body() body: { type?: string }) {
    const reportType = body?.type || 'pdf';
    const data = await this.dashboardService.generateReportExport(reportType);
    return {
      message: `${reportType.toUpperCase()} report exported successfully.`,
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Post('/interventions')
  @HttpCode(HttpStatus.CREATED)
  async createIntervention(@Body() dto: any) {
    const data = await this.dashboardService.createIntervention(dto);
    return {
      message: 'Intervention created successfully.',
      data,
    };
  }

  // --- Regions Management ---

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Post('/regions')
  @HttpCode(HttpStatus.CREATED)
  async createRegion(@Body() dto: any) {
    const data = await this.dashboardService.createRegion(dto);
    return {
      message: 'Region created successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Patch('/regions/:id')
  @HttpCode(HttpStatus.OK)
  async updateRegion(@Param('id') id: string, @Body() dto: any) {
    const data = await this.dashboardService.updateRegion(id, dto);
    return {
      message: 'Region updated successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Delete('/regions/:id')
  @HttpCode(HttpStatus.OK)
  async deleteRegion(@Param('id') id: string) {
    await this.dashboardService.deleteRegion(id);
    return {
      message: 'Region deleted successfully.',
    };
  }

  // --- Specialties Management ---

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Post('/specialties')
  @HttpCode(HttpStatus.CREATED)
  async createSpecialty(@Body() dto: any) {
    const data = await this.dashboardService.createSpecialty(dto);
    return {
      message: 'Specialty created successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Patch('/specialties/:id')
  @HttpCode(HttpStatus.OK)
  async updateSpecialty(@Param('id') id: string, @Body() dto: any) {
    const data = await this.dashboardService.updateSpecialty(id, dto);
    return {
      message: 'Specialty updated successfully.',
      data,
    };
  }

  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Delete('/specialties/:id')
  @HttpCode(HttpStatus.OK)
  async deleteSpecialty(@Param('id') id: string) {
    await this.dashboardService.deleteSpecialty(id);
    return {
      message: 'Specialty deleted successfully.',
    };
  }
}
