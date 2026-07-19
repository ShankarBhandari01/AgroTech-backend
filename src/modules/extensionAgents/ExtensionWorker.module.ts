import { Module } from '@nestjs/common';
import { ExtensionWorkerService } from './services/ExtensionWorker.service';
import { ExtensionWorkerController } from './controllers/ExtensionWorker.controller';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { PasswordService } from '../../common/utils/password.util';
import { RegisterUserUseCase } from '../auth/use-cases/register-user.usecase';
import { AuthModule } from '../auth/auth.module';
import { ExtensionWorkerRepository } from './repository/ExtensionWorker.repository';

@Module({
  imports: [AuthModule],
  controllers: [ExtensionWorkerController],
  providers: [
    PasswordService,
    ExtensionWorkerService,
    ExtensionWorkerRepository,
    DbExecutorService,
    RegisterUserUseCase,
  ],
  exports: [ExtensionWorkerModule],
})
export class ExtensionWorkerModule {}
