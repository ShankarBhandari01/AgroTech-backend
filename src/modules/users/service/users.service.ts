import { Injectable } from '@nestjs/common';
import { Trace } from '../../../common/decorators/trace.decorator';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { UserRepository } from '../../auth/repository/user.repository';
import { RegisterUserUseCase } from '../../auth/use-cases/register-user.usecase';
import { AdminUpdateUserDto, AdminUpdateUserStatusDto } from '../dto/users.dto';
import { TenantRepository } from '../../tenant/repository/tenant.repository';
import { RoleRepository } from '../../auth/repository/role.repository';
import { RedisService } from '../../../infrastructure/cache/redis.service';
import { REDIS_KEYS } from '../../../infrastructure/cache/redis.constants';
import { RegisterDto } from '../../../common/dto/register.dto';
import { TransactionService } from '../../../infrastructure/database/transaction.service';
import { DBTransaction } from '../../../infrastructure/database/types/database.types';

@Injectable()
export class UsersService {
  constructor(
    private readonly userRepository: UserRepository,
    private readonly requestContext: RequestContextService,
    private readonly registerUserUseCase: RegisterUserUseCase,
    private readonly tenantRepository: TenantRepository,
    private readonly roleRepository: RoleRepository,
    private readonly redisService: RedisService,
    private readonly transaction: TransactionService,
  ) {}

  private async invalidateUserSessions(userId: string) {
    try {
      const sessionIds = await this.redisService
        .getClient()
        .sMembers(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`);
      if (sessionIds && sessionIds.length > 0) {
        for (const sid of sessionIds) {
          await this.redisService.delete(`${REDIS_KEYS.USER_SESSION}:${sid}`);
        }
        await this.redisService
          .getClient()
          .del(`${REDIS_KEYS.USER_SESSIONS_SET}:${userId}`);
      }
    } catch (err) {
      console.error(
        `[UsersService] Failed to invalidate Redis sessions for user ${userId}:`,
        err,
      );
    }
  }

  @Trace('UsersService.getAllUsers')
  async getAllUsers(status?: string, page = 1, limit = 10, search?: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    const result = await this.userRepository.getAllUsers(
      tenantId,
      status,
      page,
      limit,
      search,
    );

    const safeData = result.data.map((u: any) => {
      const { passwordHash, ...safeUser } = u;
      return safeUser;
    });

    return {
      data: safeData,
      pagination: result.pagination,
    };
  }

  @Trace('UsersService.getUserById')
  async getUserById(id: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    const user = await this.userRepository.findById(id, tenantId);
    if (user) {
      const { passwordHash, ...safeUser } = user as any;
      return safeUser;
    }
    return null;
  }

  @Trace('UsersService.createUser')
  async createUser(dto: RegisterDto<any>) {
    return this.registerUserUseCase.execute(dto as any);
  }

  @Trace('UsersService.updateUser')
  async updateUser(id: string, dto: AdminUpdateUserDto) {
    return this.transaction.run(async (tx: DBTransaction) => {
      const tenantId = this.requestContext.getStore()?.tenantId;

      // We update fields on users table
      const { roles, userProfile, ...updateData } = dto;

      if (Object.keys(updateData).length > 0) {
        await this.userRepository.updateUser(tx, id, tenantId, updateData);
      }

      if (userProfile && roles && roles.length > 0) {
        for (const role of roles) {
          await this.userRepository.upsertProfile(tx, id, role, userProfile);
        }
      } else if (userProfile) {
        const user: any = await this.getUserById(id);
        if (user && user.roles) {
          for (const userRole of user.roles) {
            await this.userRepository.upsertProfile(
              tx,
              id,
              userRole.role.name,
              userProfile,
            );
          }
        }
      }

      // Invalidate stale user sessions in Redis so role/permission changes take effect immediately
      await this.invalidateUserSessions(id);
      return this.getUserById(id);
    });
  }

  @Trace('UsersService.updateUserStatus')
  async updateUserStatus(id: string, dto: AdminUpdateUserStatusDto) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    await this.userRepository.updateUserStatus(id, tenantId, dto.status);
    await this.invalidateUserSessions(id);
    return this.getUserById(id);
  }

  @Trace('UsersService.deleteUser')
  async deleteUser(id: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    await this.userRepository.deleteUser(id, tenantId);
    await this.invalidateUserSessions(id);
    return { success: true };
  }

  @Trace('UsersService.getRankedFarmers')
  async getRankedFarmers(
    lga?: string,
    status?: string,
    page = 1,
    limit = 10,
    isHighRisk?: boolean,
  ) {
    const store = this.requestContext.getStore();
    const tenantId = store?.tenantId;
    const userId = store?.userId;

    // Parse roles
    const rolesData = (store as any)?.roleName || [];
    let roleNames: string[] = [];
    if (Array.isArray(rolesData)) {
      roleNames = rolesData.map((r: any) =>
        typeof r === 'string'
          ? r.toUpperCase()
          : r?.role?.name?.toUpperCase() || '',
      );
    }

    const isAdmin =
      roleNames.includes('ADMIN') || roleNames.includes('SUPER_ADMIN');
    const isFieldAgent =
      roleNames.includes('EXTENSION_WORKER') ||
      roleNames.includes('FIELD_AGENT');

    let createdBy: string | undefined = undefined;
    if (isFieldAgent && !isAdmin) {
      createdBy = userId;
    }

    let minRiskScore = 50;

    if (isHighRisk && tenantId) {
      const settings = await this.tenantRepository.getTenantSettings(tenantId);
      if (settings?.minRiskScore) {
        minRiskScore = settings.minRiskScore;
      }
    }

    return this.userRepository.getRankedFarmers(
      tenantId,
      lga,
      status,
      page,
      limit,
      isHighRisk,
      minRiskScore,
      createdBy,
    );
  }

  @Trace('UsersService.reviewFarmer')
  async reviewFarmer(id: string, status: string, reason?: string) {
    const tenantId = this.requestContext.getStore()?.tenantId;
    return this.userRepository.reviewFarmer(id, tenantId, status, reason);
  }

  @Trace('UsersService.getAllRoles')
  async getAllRoles() {
    const tenantId = this.requestContext.getStore()?.tenantId;
    return await this.roleRepository.getAllRoles(tenantId);
  }
}
