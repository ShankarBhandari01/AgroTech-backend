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
import { TenantRepository } from '../../tenant/repository/tenant.repository';
import { CreateTenantDto, UpdateTenantDto } from '../../tenant/dto/tenant-management.dto';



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
    private readonly tenantRepository: TenantRepository,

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

  @Trace('AdminDashboardService.getSpecialties')
  async getSpecialties() {
    return await this.adminRepository.getSpecialties();
  }

  @Trace('AdminDashboardService.getCrops')
  async getCrops() {
    return await this.adminRepository.getCrops();
  }

  @Trace('AdminDashboardService.getTenantsManage')
  async getTenantsManage(page = 1, limit = 10, search?: string, status?: string, type?: string) {
    return await this.tenantRepository.getAllTenants(page, limit, search, status, type);
  }

  @Trace('AdminDashboardService.getTenantManageById')
  async getTenantManageById(id: string) {
    return await this.tenantRepository.getTenantManageById(id);
  }

  @Trace('AdminDashboardService.createTenantManage')
  async createTenantManage(dto: CreateTenantDto) {
    const slug = dto.slug || dto.name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/(^-|-$)/g, '');
    return await this.tenantRepository.createTenant({
      name: dto.name,
      slug,
      type: dto.type as any,
    });
  }

  @Trace('AdminDashboardService.updateTenantManage')
  async updateTenantManage(id: string, dto: UpdateTenantDto) {
    const updateData: any = {};
    if (dto.name) updateData.name = dto.name;
    if (dto.slug) updateData.slug = dto.slug;
    if (dto.type) updateData.type = dto.type;
    return await this.tenantRepository.updateTenant(id, updateData);
  }

  @Trace('AdminDashboardService.updateTenantManageStatus')
  async updateTenantManageStatus(id: string, status: string) {
    return await this.tenantRepository.updateTenantStatus(id, status);
  }

  @Trace('AdminDashboardService.deleteTenantManage')
  async deleteTenantManage(id: string) {
    return await this.tenantRepository.deleteTenant(id);
  }

  @Trace('AdminDashboardService.getReportSummary')
  async getReportSummary() {
    return await this.adminRepository.getReportSummary();
  }

  @Trace('AdminDashboardService.getInterventionsReport')
  async getInterventionsReport() {
    return await this.adminRepository.getCurrentIntervations();
  }

  @Trace('AdminDashboardService.getExtensionWorkersReport')
  async getExtensionWorkersReport() {
    return await this.adminRepository.getExtensionWorkers();
  }

  @Trace('AdminDashboardService.generateReportExport')
  async generateReportExport(type: string = 'pdf') {
    const summary = await this.adminRepository.getReportSummary();
    const interventions = await this.adminRepository.getCurrentIntervations();
    const extensionWorkers = await this.adminRepository.getExtensionWorkers();

    return {
      reportType: type,
      generatedAt: new Date().toISOString(),
      summary,
      interventions,
      extensionWorkers,
    };
  }

  @Trace('AdminDashboardService.createIntervention')
  async createIntervention(dto: any) {
    return await this.adminRepository.createIntervention(dto);
  }

  @Trace('AdminDashboardService.createRegion')
  async createRegion(dto: any) {
    return await this.adminRepository.createRegion(dto);
  }

  @Trace('AdminDashboardService.updateRegion')
  async updateRegion(id: string, dto: any) {
    return await this.adminRepository.updateRegion(id, dto);
  }

  @Trace('AdminDashboardService.deleteRegion')
  async deleteRegion(id: string) {
    return await this.adminRepository.deleteRegion(id);
  }

  @Trace('AdminDashboardService.createSpecialty')
  async createSpecialty(dto: any) {
    return await this.adminRepository.createSpecialty(dto);
  }

  @Trace('AdminDashboardService.updateSpecialty')
  async updateSpecialty(id: string, dto: any) {
    return await this.adminRepository.updateSpecialty(id, dto);
  }

  @Trace('AdminDashboardService.deleteSpecialty')
  async deleteSpecialty(id: string) {
    return await this.adminRepository.deleteSpecialty(id);
  }
}
