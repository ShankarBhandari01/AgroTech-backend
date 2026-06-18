import { Module } from '@nestjs/common';
import { AgentService } from './agent.service';
import { AgentController } from './agent.controller';
import { AgentUseCase } from './use-cases/agent.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { AgentRepository } from '../field-agents/repository/agent.repository';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { PasswordService } from '../../common/utils/password.util';

@Module({
  controllers: [AgentController],
  providers: [
    PasswordService,
    AgentService,
    AgentUseCase,
    LoggerService,
    AgentRepository,
    DbExecutorService,
  ],
})
export class AgentModule {}
