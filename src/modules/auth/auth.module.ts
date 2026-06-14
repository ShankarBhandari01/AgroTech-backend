import { Module } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { ConfigModule, ConfigService } from '@nestjs/config';

import { AuthController } from './auth.controller';
import { AuthService } from './auth.service';
import { JwtStrategy } from '../../common/strategies/jwt.strategy';
import { UserRepository } from './repository/user.repository';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { PasswordService } from '../../common/utils/password.util';
import { LoginUserUseCase } from './use-cases/login.usecase';
import { TenantRepository } from '../tenant/repository/tenant.repository';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { RequestContextService } from '../../context/request-context.service';
import { RoleUseCase } from './use-cases/role.usecase';
import { RoleRepository } from './repository/role.repository';
import { AssignPermissionsToRoleUseCase } from './use-cases/assign-permissions-to-role.usecase';
import { RolePermissionRepositoryImpl } from './repository/role.permission.repositoryImpl';
import { RolePermissionRepository } from './repository/role.permission.repository';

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
    RoleUseCase,
    LoginUserUseCase,
    RegisterUserUseCase,
    AssignPermissionsToRoleUseCase,
    AuthService,
    JwtStrategy,
    UserRepository,
    PasswordService,
    TenantRepository,
    LoggerService,
    DbExecutorService,
    RequestContextService,
    RoleRepository,
    {
      provide: RolePermissionRepository,
      useClass: RolePermissionRepositoryImpl,
    },
  ],
  exports: [JwtModule, PasswordService],
})
export class AuthModule {}
