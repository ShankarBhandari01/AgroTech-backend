import { Module } from '@nestjs/common';
import { AgentService } from './agent.service';
import { AgentController } from './agent.controller';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { AgentRepository } from '../field-agents/repository/agent.repository';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { PasswordService } from '../../common/utils/password.util';
import { RegisterUserUseCase } from '../../modules/auth/use-cases/register-user.usecase';
import { AuthModule } from '../auth/auth.module';
import { FarmerService } from '../farmers/service/farmer.service';
import { FarmerRepository } from '../farmers/repository/farmer.repository';

@Module({
  imports: [AuthModule],
  controllers: [AgentController],
  providers: [
    PasswordService,
    AgentService,
    AgentRepository,
    DbExecutorService,
    RegisterUserUseCase,
  ],
  exports: [AgentModule],
})
export class AgentModule {}
