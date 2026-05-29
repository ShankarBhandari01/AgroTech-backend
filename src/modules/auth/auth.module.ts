import { Module } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { ConfigModule, ConfigService } from '@nestjs/config';

import { AuthController } from './auth.controller';
import { AuthService } from './auth.service';
import { JwtStrategy } from '../../common/strategies/jwt.strategy';
import { UserRepository } from './user.repository';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { PasswordService } from '../../common/utils/password.util';
import { LoginUserUseCase } from './use-cases/login.usecase';
import { TenantRepository } from '../tenant/repository/tenant.repository';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';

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
    LoggerService,
    DbExecutorService,
  ],
  exports: [JwtModule, PasswordService],
})
export class AuthModule {}
