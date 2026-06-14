import { Module } from '@nestjs/common';
import { AgentService } from './agent.service';
import { AgentController } from './agent.controller';
import { AgentUseCase } from './use-cases/agent.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Module({
  controllers: [AgentController],
  providers: [AgentService, AgentUseCase, LoggerService],
})
export class AgentModule {}
