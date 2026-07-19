import { Module } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { ConfigModule, ConfigService } from '@nestjs/config';

import { AuthController } from './controller/auth.controller';
import { AuthService } from './service/auth.service';
import { JwtStrategy } from '../../common/strategies/jwt.strategy';
import { UserRepository } from './repository/user.repository';
import { RegisterUserUseCase } from './use-cases/register-user.usecase';
import { PasswordService } from '../../common/utils/password.util';
import { LoginUserUseCase } from './use-cases/login.usecase';
import { TenantRepository } from '../tenant/repository/tenant.repository';
import { DbExecutorService } from '../../infrastructure/database/db-executor.service';
import { RoleUseCase } from './use-cases/role.usecase';
import { RoleRepository } from './repository/role.repository';
import { AssignPermissionsToRoleUseCase } from './use-cases/assign-permissions-to-role.usecase';
import { RolePermissionRepositoryImpl } from './repository/role.permission.repositoryImpl';
import { RolePermissionRepository } from './repository/role.permission.repository';
import { JwtTokenService } from './service/jwt.token.service';
import { UserUseCase } from './use-cases/user.usecase';
import { RefreshTokenUseCase } from './use-cases/refresh-token.usecase';

@Module({
  imports: [ConfigModule, JwtModule.register({})],
  controllers: [AuthController],
  providers: [
    RoleUseCase,
    LoginUserUseCase,
    RegisterUserUseCase,
    UserUseCase,
    RefreshTokenUseCase,
    AssignPermissionsToRoleUseCase,
    AuthService,
    JwtStrategy,
    JwtTokenService,
    UserRepository,
    PasswordService,
    TenantRepository,
    DbExecutorService,
    RoleRepository,
    {
      provide: RolePermissionRepository,
      useClass: RolePermissionRepositoryImpl,
    },
  ],
  exports: [
    JwtModule,
    PasswordService,
    LoginUserUseCase,
    RegisterUserUseCase,
    UserUseCase,
    RoleRepository,
    UserRepository,
    TenantRepository,
  ],
})
export class AuthModule {}
