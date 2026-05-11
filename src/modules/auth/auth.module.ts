import { Module } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { ConfigModule, ConfigService } from '@nestjs/config';

import { AuthController } from './auth.controller';
import { AuthService } from './auth.service';
import { JwtStrategy } from '../../common/strategies/jwt.strategy';
import { User } from 'lucide-react';
import { UserRepository } from './user.repository';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { PasswordService } from '../../common/utils/password.util';
import { TenantService } from '../tenant/tenant.service';
import { TransactionService } from '../../infrastructure/database/transaction.service';
import { LoginUserUseCase } from './use-cases/login.usecase';
import { TenantRepository } from '../tenant/repository/tenant.repository';

@Module({
  imports: [
    ConfigModule,

    JwtModule.registerAsync({
      inject: [ConfigService],
      useFactory: (config: ConfigService) => ({
        secret: config.get<string>('JWT_SECRET'),
        signOptions: {
          expiresIn: '15m',
        },
      }),
    }),
  ],
  controllers: [AuthController],
  providers: [
    LoginUserUseCase,
    RegisterUserUseCase,
    AuthService,
    JwtStrategy,
    UserRepository,
    PasswordService,
    TenantRepository,
  ],
  exports: [JwtModule, PasswordService],
})
export class AuthModule {}
