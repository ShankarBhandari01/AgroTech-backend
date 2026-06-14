import { Injectable } from "@nestjs/common";
import { AgentUseCase } from "./use-cases/agent.usecase";
import { BaseService } from "../../shared/base/base.service";
import { LoggerService } from "../../infrastructure/logger/logger.service";
import { DataCollectorDto } from "./dto/dto.agent.data.collector";

@Injectable()
export class AgentService extends BaseService {
  constructor(
    private readonly agentUseCase: AgentUseCase,
    logger: LoggerService,
  ) {
    super(logger);
  }

  async createAgent(dataCollectorDto: DataCollectorDto) {
    // run the validation logic for the dataCollectorDto here if needed
    await this.agentUseCase.execute(dataCollectorDto);
  }
}
