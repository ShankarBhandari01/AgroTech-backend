import { Injectable } from '@nestjs/common';
import { eq } from 'drizzle-orm';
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
  regions,
} from '../../../shared/constants/data';
import { NIGERIAN_STATES } from '../../../shared/constants/nigerian-states';
import { regions as regionsSchema } from '../../../infrastructure/database/schemas/regions/regions';
import { crops as cropsSchema } from '../../../infrastructure/database/schemas/crop/crop.schema';
import { cropHealth as cropHealthSchema } from '../../../infrastructure/database/schemas/crop/crop-health.schema';
import { tenantSettings } from '../../../infrastructure/database/schemas/tenants/tenant-settings.schema';
import { specialties } from '../../../infrastructure/database/schemas/speciality/specialties.schema';
import { interventions as interventionsSchema } from '../../../infrastructure/database/schemas/interventions/interventions.schema';
import { roles as rolesSchema } from '../../../infrastructure/database/schemas/roles/role.schema';
import { userRoles as userRolesSchema } from '../../../infrastructure/database/schemas/roles/user.roles';
import { extensionWorkerProfiles as extensionWorkerProfilesSchema } from '../../../infrastructure/database/schemas/users/extension-worker-profiles';
import { users as usersSchema } from '../../../infrastructure/database/schemas/users/user.schema';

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
    return this.dbExecutor.execute(async () => {
      // 1. Check if crops exist, if not, seed them
      let dbCrops = await this.dbService.db.query.crops.findMany();
      if (dbCrops.length === 0) {
        const defaultCrops = [
          'wheat',
          'maize',
          'rice',
          'sorghum',
          'cassava',
          'soybean',
        ].map((c) => ({ name: c }));
        dbCrops = await this.dbService.db
          .insert(cropsSchema)
          .values(defaultCrops)
          .returning();
      }

      // 2. Check if crop_health exists, if not, seed it
      let healthData = await this.dbService.db
        .select({
          regionId: cropHealthSchema.regionId,
          cropName: cropsSchema.name,
          ndviScore: cropHealthSchema.ndviScore,
          pestPressure: cropHealthSchema.pestPressure,
          diseaseIncidence: cropHealthSchema.diseaseIncidence,
          yieldForecastPct: cropHealthSchema.yieldForecastPct,
          stage: cropHealthSchema.stage,
        })
        .from(cropHealthSchema)
        .leftJoin(cropsSchema, eq(cropHealthSchema.cropId, cropsSchema.id));

      if (healthData.length === 0) {
        let dbCrops = await this.dbService.db.query.crops.findMany();
        if (dbCrops.length === 0) {
          const defaultCrops = [
            'wheat',
            'maize',
            'rice',
            'sorghum',
            'cassava',
            'soybean',
          ].map((c) => ({ name: c }));
          dbCrops = await this.dbService.db
            .insert(cropsSchema)
            .values(defaultCrops)
            .returning();
        }

        const dbRegions = await this.dbService.db.query.regions.findMany({
          limit: 6,
        });
        if (dbRegions.length > 0) {
          const insertData = dbRegions.map((region, i) => {
            const crop = dbCrops[i % dbCrops.length];
            return {
              regionId: region.id,
              cropId: crop.id,
              ndviScore: 0.65 + Math.random() * 0.25,
              pestPressure: Math.floor(Math.random() * 40),
              diseaseIncidence: Math.floor(Math.random() * 20),
              yieldForecastPct: 70 + Math.floor(Math.random() * 25),
              stage: ['vegetative', 'flowering', 'grain_fill', 'harvest'][
                Math.floor(Math.random() * 4)
              ],
            };
          });
          await this.dbService.db.insert(cropHealthSchema).values(insertData);

          healthData = await this.dbService.db
            .select({
              regionId: cropHealthSchema.regionId,
              cropName: cropsSchema.name,
              ndviScore: cropHealthSchema.ndviScore,
              pestPressure: cropHealthSchema.pestPressure,
              diseaseIncidence: cropHealthSchema.diseaseIncidence,
              yieldForecastPct: cropHealthSchema.yieldForecastPct,
              stage: cropHealthSchema.stage,
            })
            .from(cropHealthSchema)
            .leftJoin(cropsSchema, eq(cropHealthSchema.cropId, cropsSchema.id));
        }
      }

      return healthData.map((h) => ({
        region_id: h.regionId,
        crop: h.cropName || 'unknown',
        ndvi_score: h.ndviScore,
        pest_pressure: h.pestPressure,
        disease_incidence: h.diseaseIncidence,
        yield_forecast_pct: h.yieldForecastPct,
        stage: h.stage,
      }));
    });
  }
  async getDashboardActiveAlerts() {
    return this.dbExecutor.execute(async () => {
      const dbRegions = await this.dbService.db.query.regions.findMany({
        limit: alerts.length,
      });
      return alerts.map((a, i) => {
        const region = dbRegions[i % dbRegions.length];
        return {
          ...a,
          region_id: region ? region.id : a.region_id,
          region_name: region ? region.name : a.region_name,
        };
      });
    });
  }
  async getWeatherToday() {
    return this.dbExecutor.execute(async () => {
      const dbRegions = await this.dbService.db.query.regions.findMany({
        limit: weatherData.length,
      });
      return weatherData.map((w, i) => {
        const region = dbRegions[i % dbRegions.length];
        return {
          ...w,
          region_id: region ? region.id : w.region_id,
          region_name: region ? region.name : w.region_name,
        };
      });
    });
  }
  async getCurrentIntervations() {
    return this.dbExecutor.execute(async () => {
      let dbInterventions = await this.dbService.db.query.interventions.findMany({
        with: {
          region: true,
          worker: true,
        },
      });

      if (dbInterventions.length === 0) {
        const dbRegions = await this.dbService.db.query.regions.findMany({ limit: 10 });
        const dbWorkers = await this.getExtensionWorkers();

        const defaultSeed = interventions.map((inv, i) => {
          const region = dbRegions[i % dbRegions.length];
          const worker = dbWorkers[i % dbWorkers.length];
          return {
            title: inv.alert_id ? `Intervention for Alert ${inv.alert_id}` : 'Field Assessment & Crop Protection',
            regionId: region?.id || null,
            extensionWorkerId: worker?.user_id || worker?.id || null,
            type: inv.type || 'pest_control',
            status: inv.status || 'pending',
            scheduledDate: inv.scheduled_date || '2026-07-25',
            notes: inv.notes || 'Routine check',
            outcome: inv.outcome || null,
          };
        });

        try {
          const inserted = await this.dbService.db
            .insert(interventionsSchema)
            .values(defaultSeed as any)
            .returning();

          dbInterventions = await this.dbService.db.query.interventions.findMany({
            with: {
              region: true,
              worker: true,
            },
          });
        } catch (e) {
          // Fallback if insertion fails
          return interventions.map((inv, i) => {
            const region = dbRegions[i % dbRegions.length];
            return {
              ...inv,
              region_name: region ? region.name : inv.region_name,
            };
          });
        }
      }

      return dbInterventions.map((inv) => ({
        id: inv.id,
        alert_id: inv.title,
        title: inv.title,
        region_id: inv.regionId,
        region_name: inv.region?.name || 'Unassigned',
        type: inv.type,
        worker_id: inv.extensionWorkerId,
        worker_name: inv.worker ? `${inv.worker.firstName} ${inv.worker.lastName}` : 'Field Agent',
        scheduled_date: inv.scheduledDate,
        status: inv.status,
        notes: inv.notes,
        outcome: inv.outcome,
      }));
    });
  }

  async getExtensionWorkers() {
    return this.dbExecutor.execute(async () => {
      // Query users table joined with userRoles and roles for EXTENSION_WORKER role
      const extensionRole = await this.dbService.db.query.roles.findFirst({
        where: eq(rolesSchema.name, 'EXTENSION_WORKER'),
      });

      const userRoleLinks = extensionRole
        ? await this.dbService.db.query.userRoles.findMany({
            where: eq(userRolesSchema.roleId, extensionRole.id),
          })
        : [];

      const userIds = userRoleLinks.map((ur) => ur.userId);

      const dbWorkers = await this.dbService.db.query.extensionWorkerProfiles.findMany({
        with: {
          user: true,
          region: true,
          specialties: {
            with: {
              specialty: true,
            },
          },
        },
      });

      const allInterventions = await this.dbService.db.query.interventions.findMany();

      if (dbWorkers.length > 0 || userIds.length > 0) {
        const workerMap = new Map();

        // 1. Add records from extensionWorkerProfiles
        for (const w of dbWorkers) {
          const caseload = allInterventions.filter(
            (i) => i.extensionWorkerId === w.userId && (i.status === 'pending' || i.status === 'in_progress')
          ).length;

          workerMap.set(w.userId, {
            id: w.id,
            user_id: w.userId,
            name: w.user ? `${w.user.firstName} ${w.user.lastName}` : 'Extension Agent',
            email: w.user?.email || 'worker@agritech.org',
            phone: w.user?.phone || '+234 800 000 0000',
            region_id: w.regionId,
            region_name: w.region?.name || 'Unassigned',
            active_cases: caseload || w.activeCases || 0,
            specialty: w.specialties?.map((s) => s.specialty?.name || 'Agronomy') || ['Agronomy'],
          });
        }

        // 2. Add users with EXTENSION_WORKER role who don't have a profile record yet
        if (userIds.length > 0) {
          const extensionUsers = await this.dbService.db.query.users.findMany();
          const filteredUsers = extensionUsers.filter((u) => userIds.includes(u.id));

          const dbRegions = await this.dbService.db.query.regions.findMany();

          for (const u of filteredUsers) {
            if (!workerMap.has(u.id)) {
              const caseload = allInterventions.filter(
                (i) => i.extensionWorkerId === u.id && (i.status === 'pending' || i.status === 'in_progress')
              ).length;

              const region = dbRegions[0];
              workerMap.set(u.id, {
                id: u.id,
                user_id: u.id,
                name: `${u.firstName} ${u.lastName}`,
                email: u.email,
                phone: u.phone || '+234 800 000 0000',
                region_id: region?.id || null,
                region_name: region?.name || 'Unassigned',
                active_cases: caseload,
                specialty: ['Agronomy', 'Soil Science'],
              });
            }
          }
        }

        if (workerMap.size > 0) {
          return Array.from(workerMap.values());
        }
      }

      const dbRegions = await this.dbService.db.query.regions.findMany();
      return extensionWorkers.map((w, i) => {
        const region = dbRegions[i % dbRegions.length];
        return {
          ...w,
          region_id: region ? region.id : w.region_id,
        };
      });
    });
  }

  async createIntervention(data: {
    title: string;
    regionId?: string;
    extensionWorkerId?: string;
    type: string;
    status?: string;
    scheduledDate?: string;
    notes?: string;
    outcome?: string;
  }) {
    return this.dbExecutor.execute(async () => {
      const [inserted] = await this.dbService.db
        .insert(interventionsSchema)
        .values({
          title: data.title,
          regionId: data.regionId || null,
          extensionWorkerId: data.extensionWorkerId || null,
          type: data.type,
          status: data.status || 'pending',
          scheduledDate: data.scheduledDate || new Date().toISOString().slice(0, 10),
          notes: data.notes || null,
          outcome: data.outcome || null,
        })
        .returning();
      return inserted;
    });
  }
  async getReportSummary() {
    return this.dbExecutor.execute(async () => {
      const workers = await this.getExtensionWorkers();
      const currentInterventions = await this.getCurrentIntervations();

      const alertTrendData = [
        { week: 'Wk 1', critical: 12, high: 24, medium: 45, low: 80 },
        { week: 'Wk 2', critical: 9, high: 30, medium: 50, low: 75 },
        { week: 'Wk 3', critical: 15, high: 20, medium: 60, low: 90 },
        { week: 'Wk 4', critical: 8, high: 18, medium: 40, low: 85 },
        { week: 'Wk 5', critical: 14, high: 28, medium: 52, low: 95 },
        { week: 'Wk 6', critical: 6, high: 15, medium: 38, low: 70 },
      ];

      return {
        alertTrendData,
        totalInterventions: currentInterventions.length,
        totalWorkers: workers.length,
        completedInterventions: currentInterventions.filter((i) => i.status === 'completed').length,
        inProgressInterventions: currentInterventions.filter((i) => i.status === 'in_progress').length,
      };
    });
  }
  async getRegions() {
    return this.dbExecutor.execute(async () => {
      let dbRegions = await this.dbService.db.query.regions.findMany();

      return dbRegions.map((region) => ({
        id: region.id,
        name: region.name,
        district: region.district,
        coordinates: {
          lat: Number(region.latitude),
          lng: Number(region.longitude),
        },
        area_hectares: region.areaHectares,
        farmers_count: region.farmersCount,
      }));
    });
  }

  async getTenants() {
    return this.dbExecutor.execute(async () => {
      const dbTenants = await this.dbService.db.query.tenants.findMany({
        columns: {
          id: true,
          name: true,
        },
      });
      return dbTenants;
    });
  }

  async getSpecialties() {
    return this.dbExecutor.execute(async () => {
      let list = await this.dbService.db.query.specialties.findMany();
      if (list.length === 0) {
        const defaults = [
          { name: 'Soil Science', description: 'Soil health, testing, and nutrient management' },
          { name: 'Crop Protection', description: 'Pest, weed, and disease prevention' },
          { name: 'Agronomy', description: 'Crop production, field management, and yields' },
          { name: 'Irrigation & Water', description: 'Water conservation and irrigation systems' },
          { name: 'Pest Control', description: 'Integrated pest management and biosecurity' },
          { name: 'Livestock Care', description: 'Animal husbandry and veterinary support' },
        ];
        list = await this.dbService.db
          .insert(specialties)
          .values(defaults)
          .returning();
      }
      return list;
    });
  }

  async getCrops() {
    return this.dbExecutor.execute(async () => {
      let list = await this.dbService.db.query.crops.findMany();
      if (list.length === 0) {
        const defaultCrops = [
          'Maize',
          'Cassava',
          'Rice',
          'Sorghum',
          'Wheat',
          'Soybean',
          'Yam',
          'Millet',
          'Groundnut',
          'Cowpea',
          'Vegetables',
          'Cotton',
          'Cocoa',
          'Oil Palm',
          'Sugarcane',
        ].map((c) => ({ name: c }));
        list = await this.dbService.db
          .insert(cropsSchema)
          .values(defaultCrops)
          .returning();
      }
      return list;
    });
  }

  async createRegion(dto: any) {
    return this.dbExecutor.execute(async () => {
      const [newRegion] = await this.dbService.db
        .insert(regionsSchema)
        .values({
          name: dto.name,
          district: dto.district || dto.name,
          latitude: dto.latitude?.toString() || '9.0765',
          longitude: dto.longitude?.toString() || '7.3986',
          areaHectares: dto.areaHectares ? parseInt(dto.areaHectares) : 15000,
          farmersCount: dto.farmersCount ? parseInt(dto.farmersCount) : 120,
        })
        .returning();
      return newRegion;
    });
  }

  async updateRegion(id: string, dto: any) {
    return this.dbExecutor.execute(async () => {
      const updateData: any = {};
      if (dto.name) updateData.name = dto.name;
      if (dto.district) updateData.district = dto.district;
      if (dto.latitude !== undefined) updateData.latitude = dto.latitude.toString();
      if (dto.longitude !== undefined) updateData.longitude = dto.longitude.toString();
      if (dto.areaHectares !== undefined) updateData.areaHectares = parseInt(dto.areaHectares);
      if (dto.farmersCount !== undefined) updateData.farmersCount = parseInt(dto.farmersCount);

      const [updated] = await this.dbService.db
        .update(regionsSchema)
        .set(updateData)
        .where(eq(regionsSchema.id, id))
        .returning();
      return updated;
    });
  }

  async deleteRegion(id: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .delete(regionsSchema)
        .where(eq(regionsSchema.id, id));
      return { id };
    });
  }

  async createSpecialty(dto: any) {
    return this.dbExecutor.execute(async () => {
      const [newSpecialty] = await this.dbService.db
        .insert(specialties)
        .values({
          name: dto.name,
          description: dto.description || '',
        })
        .returning();
      return newSpecialty;
    });
  }

  async updateSpecialty(id: string, dto: any) {
    return this.dbExecutor.execute(async () => {
      const updateData: any = {};
      if (dto.name) updateData.name = dto.name;
      if (dto.description !== undefined) updateData.description = dto.description;

      const [updated] = await this.dbService.db
        .update(specialties)
        .set(updateData)
        .where(eq(specialties.id, id))
        .returning();
      return updated;
    });
  }

  async deleteSpecialty(id: string) {
    return this.dbExecutor.execute(async () => {
      await this.dbService.db
        .delete(specialties)
        .where(eq(specialties.id, id));
      return { id };
    });
  }
}
