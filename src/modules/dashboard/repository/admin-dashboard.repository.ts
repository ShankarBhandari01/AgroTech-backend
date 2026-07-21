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
      const dbRegions = await this.dbService.db.query.regions.findMany({
        limit: interventions.length,
      });
      return interventions.map((inv, i) => {
        const region = dbRegions[i % dbRegions.length];
        return {
          ...inv,
          region_name: region ? region.name : inv.region_name,
        };
      });
    });
  }
  async getExtensionWorkers() {
    return extensionWorkers;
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
}
