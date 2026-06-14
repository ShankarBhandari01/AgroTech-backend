import { Injectable } from "@nestjs/common";
import { LoggerService } from "../../../infrastructure/logger/logger.service";
import { DataCollectorDto } from "../dto/dto.agent.data.collector";

@Injectable()
export class AgentUseCase {
  constructor(
    private readonly logger: LoggerService,
  ) {}
    async execute(dataCollectorDto: DataCollectorDto) {

    }
}