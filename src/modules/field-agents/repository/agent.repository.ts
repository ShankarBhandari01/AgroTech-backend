import { Injectable } from '@nestjs/common';
import { BaseRepository } from '../../../shared/base/base.repository';
import { DrizzleService } from '../../../infrastructure/database/drizzle.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { DataCollectorDto } from '../dto/dto.agent.data.collector';
import { DbExecutorService } from '../../../infrastructure/database/db-executor.service';
import {dataCollectorScheme} from '../../../infrastructure/database/schema/data.collector'

@Injectable()
export class AgentRepository extends BaseRepository {
  constructor(
    private readonly dbExecutor:DbExecutorService,
    readonly dbService: DrizzleService,
    readonly logger: LoggerService,
  ) {
    super(dbExecutor, dbService, logger);
  }

  async createAgent(dto:DataCollectorDto):Promise<any>{
    return this.dbExecutor.execute(async()=>{
      return this.dbService.db.insert(dataCollectorScheme).values(dto).returning();
    })
  }
}
