import {
  ConflictException,
  Injectable,
  InternalServerErrorException,
} from '@nestjs/common';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { RegisterUserUseCase } from '../../modules/auth/use-cases/register-user.usecase';
import { RegisterDto } from '../../common/dto/register.dto';
import { Trace } from '../../common/decorators/trace.decorator';
import { LoginUserUseCase } from '../../modules/auth/use-cases/login.usecase';
import { Role } from '../../common/types/role.type';
import { LoginDto } from '../../common/dto/login.dto';
@Injectable()
export class BaseService {
  constructor(
    readonly registerUseCase: RegisterUserUseCase,
    readonly loginUseCase: LoginUserUseCase,
    readonly logger: LoggerService,
  ) {}

  @Trace('BaseService.register')
  async register(dto: RegisterDto): Promise<{
    id: string;
    email: string;
    tenantId: string;
    slug: string;
  }> {
    try {
      const { user, tenant } = await this.registerUseCase.execute(dto);
      return {
        id: user.id,
        email: user.email,
        tenantId: tenant.id,
        slug: tenant.slug,
      };
    } catch (error: any) {
      this.logger.error('Registration error:', error.message);
      if (error instanceof ConflictException) throw error;
      throw new InternalServerErrorException(
        'Registration failed ' + error.message,
      );
    }
  }

  @Trace('BaseService.login')
  async login(dto: LoginDto): Promise<{
    accessToken: string;
    refreshToken: string;
    user: {
      id: string;
      email: string;
      role: Role;
    };
  }> {
    return this.loginUseCase.execute(dto.email, dto.password);
  }
}
