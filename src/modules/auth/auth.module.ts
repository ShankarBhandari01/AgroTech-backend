import { Module, forwardRef } from '@nestjs/common';
import { JwtModule } from '@nestjs/jwt';
import { ConfigModule } from '@nestjs/config';
import { PredictionModule } from '../machine-learning/prediction.module';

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

import { SessionController } from './controller/session.controller';
import { SessionService } from './service/session.service';
import { SessionRepository } from './repository/session.repository';

@Module({
  imports: [ConfigModule, JwtModule.register({}), forwardRef(() => PredictionModule)],
  controllers: [AuthController, SessionController],
  providers: [
    RoleUseCase,
    LoginUserUseCase,
    RegisterUserUseCase,
    UserUseCase,
    RefreshTokenUseCase,
    AssignPermissionsToRoleUseCase,
    AuthService,
    SessionService,
    SessionRepository,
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
    JwtTokenService,
    PasswordService,
    LoginUserUseCase,
    RegisterUserUseCase,
    UserUseCase,
    RoleRepository,
    UserRepository,
    TenantRepository,
    SessionRepository,
    AssignPermissionsToRoleUseCase,
  ],
})
export class AuthModule {}
