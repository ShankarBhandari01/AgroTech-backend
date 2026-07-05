import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { farmers } from '../../../infrastructure/database/schema/farmer.schema';
import { eq } from 'drizzle-orm';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import { Injectable } from '@nestjs/common';

@Injectable()
export class FarmerRepository {
  constructor(
    readonly dbExecutor: DbExecutorService,
    readonly dbService: DrizzleService,
  ) {}

  async createFarmer(farmerDto: CreateFarmerDto) {
    const farmer = await this.dbService.db
      .insert(farmers)
      .values(farmerDto)
      .returning();
    return farmer[0];
  }

  async getFarmerById(id: string) {
    const farmer = await this.dbService.db
      .select()
      .from(farmers)
      .where(eq(farmers.id, id))
      .get();
    return farmer;
  }

  async updateFarmer(id: string, updateFarmerDto: CreateFarmerDto) {
    const farmer = await this.dbService.db
      .update(farmers)
      .set(updateFarmerDto)
      .where(eq(farmers.id, id))
      .returning();
    return farmer[0];
  }

  async deleteFarmer(id: string) {
    const farmer = await this.dbService.db
      .delete(farmers)
      .where(eq(farmers.id, id))
      .returning();
    return farmer[0];
  }
  async getAllFarmerswithpagination(limit: number, offset: number) {
    if (limit <= 0 || offset < 0) {
      throw new Error(
        'Limit must be greater than 0 and offset must be non-negative',
      );
    }
    const farmersList = await this.dbService.db
      .select()
      .from(farmers)
      .limit(limit)
      .offset(offset)
      .all();
    return farmersList;
  }
}
