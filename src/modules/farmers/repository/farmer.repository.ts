import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { farmersProfiles } from '../../../infrastructure/database/schemas/users/farmer.schema';
import { eq, count } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { Injectable } from '@nestjs/common';
import { farmerMlProfiles } from '../../../infrastructure/database/schemas/farmersML/farmer-ml-profiles.schema';
import { Farmer } from '../dto/farmer.dto';

@Injectable()
export class FarmerRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
  ) {}
  async createProfileTx(tx: any, data) {}

  async createFarmer(farmerDto: CreateFarmerDto) {
    const farmer = await this.dbService.db
      .insert(farmersProfiles)
      .values(farmerDto)
      .returning();
    return farmer[0];
  }

  async createFarmersList(farmersDtos: CreateFarmerDto[]) {
    const farmerslist = await this.dbService.db
      .insert(farmersProfiles)
      .values(farmersDtos)
      .returning();
    return farmerslist;
  }
  async getAllFarmers() {
    const farmersList = await this.dbService.db.select().from(farmersProfiles);
    return farmersList;
  }

  async getFarmerById(id: string): Promise<Farmer> {
    const farmer = await this.dbService.db
      .select()
      .from(farmersProfiles)
      .where(eq(farmersProfiles.userId, id));
    return farmer[0];
  }
  async getFarmerMlProfileByFarmerId(farmerId: string) {
    const farmerMlProfile = await this.dbService.db
      .select()
      .from(farmerMlProfiles)
      .where(eq(farmerMlProfiles.farmerId, farmerId));
    return farmerMlProfile[0];
  }

  async updateFarmer(id: string, updateFarmerDto: CreateFarmerDto) {
    const farmer = await this.dbService.db
      .update(farmersProfiles)
      .set(updateFarmerDto)
      .where(eq(farmersProfiles.userId, id))
      .returning();
    return farmer[0];
  }

  async deleteFarmer(id: string) {
    const farmer = await this.dbService.db
      .delete(farmersProfiles)
      .where(eq(farmersProfiles.userId, id))
      .returning();
    return farmer[0];
  }

  async getAllFarmersWithPagination(page = 1, limit = 10) {
    if (page <= 0 || limit <= 0) {
      throw new Error('Page and limit must be greater than 0');
    }

    const offset = (page - 1) * limit;

    const [farmersList, totalResult] = await Promise.all([
      this.dbService.db
        .select()
        .from(farmersProfiles)
        .limit(limit)
        .offset(offset),

      this.dbService.db.select({ total: count() }).from(farmersProfiles),
    ]);

    const total = Number(totalResult[0].total);
    const totalPages = Math.ceil(total / limit);

    return {
      data: farmersList,
      pagination: {
        page,
        limit,
        total,
        totalPages,
        hasNextPage: page < totalPages,
        hasPreviousPage: page > 1,
      },
    };
  }
}
