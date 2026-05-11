import {
  ConflictException,
  Injectable,
  InternalServerErrorException,
} from '@nestjs/common';
import { LoginDto } from '../../common/dto/login.dto';
import { RegisterDto } from '../../common/dto/register.dto';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { LoginUserUseCase } from './use-cases/login.usecase';

@Injectable()
export class AuthService {
  constructor(
    private readonly registerUseCase: RegisterUserUseCase,
    private readonly loginUseCase: LoginUserUseCase,
  ) {}
  async register(dto: RegisterDto) {
    try {
      const { user, tenant } = await this.registerUseCase.execute(dto);

      return {
        id: user.id,
        email: user.email,
        tenantId: tenant.id,
        slug: tenant.slug,
      };
    } catch (error) {
      console.error('Registration error:', error);
      if (error instanceof ConflictException) throw error;
      throw new InternalServerErrorException('Registration failed');
    }
  }

  async login(dto: LoginDto) {
    return this.loginUseCase.execute(dto.email, dto.password);
  }
}
