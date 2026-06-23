import { Injectable } from '@nestjs/common';
import { BaseService } from '../../shared/base/base.service';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { LoginUserUseCase } from '../../modules/auth/use-cases/login.usecase';
import { RegisterUserUseCase } from '../../modules/auth/use-cases/register-user.usecase';

@Injectable()
export class AgentService extends BaseService {
  constructor(
    readonly registerUseCase: RegisterUserUseCase,
    readonly loginUseCase: LoginUserUseCase,
    readonly logger: LoggerService,
  ) {
    super(registerUseCase, loginUseCase, logger);
  }
}
