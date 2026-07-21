import { BadRequestException, ConflictException, HttpException, Injectable } from '@nestjs/common';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { RegisterUserUseCase } from '../../modules/auth/use-cases/register-user.usecase';
import { RegisterDto } from '../../common/dto/register.dto';
import { Trace } from '../../common/decorators/trace.decorator';
import { LoginUserUseCase } from '../../modules/auth/use-cases/login.usecase';
import { LoginDto } from '../../common/dto/login.dto';
@Injectable()
export class BaseService {
  constructor(
    readonly registerUseCase: RegisterUserUseCase,
    readonly loginUseCase: LoginUserUseCase,
    readonly logger: LoggerService,
  ) {}

  @Trace('BaseService.register')
  async register(dto: RegisterDto<any>): Promise<any> {
    try {
      const createdUser = await this.registerUseCase.execute(dto);
      return createdUser;
    } catch (error: any) {
      this.logger.error('Registration error:', error.message);

      if (error instanceof ConflictException) throw error;
      throw new BadRequestException('Registration failed ' + error.message);
    }
  }

  @Trace('BaseService.login')
  async login(dto: LoginDto, meta?: { userAgent: string; ipAddress: string }) {
    return this.loginUseCase.execute(dto.email, dto.password, meta);
  }
}
