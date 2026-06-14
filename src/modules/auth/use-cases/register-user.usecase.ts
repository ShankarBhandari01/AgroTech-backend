import { Injectable, ConflictException } from '@nestjs/common';

import { TransactionService } from '../../../infrastructure/database/transaction.service';
import { RoleEnum } from '../../../common/enums/role.enum';
import { slugify } from '../../../common/utils/slugify.util';
import { UserRepository } from '../repository/user.repository';
import { TenantRepository } from '../../tenant/repository/tenant.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { DBTransaction } from '../../../infrastructure/database/types/database.types';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RegisterDto } from '../../../common/dto/register.dto';
import { RoleRepository } from '../repository/role.repository';

@Injectable()
export class RegisterUserUseCase {
  constructor(
    private readonly RoleRepository: RoleRepository,
    private readonly users: UserRepository,
    private readonly tenants: TenantRepository,
    private readonly transaction: TransactionService,
    private readonly passwordService: PasswordService,
    private readonly logger: LoggerService,
  ) {}

  async execute(dto: RegisterDto) {
    return this.transaction.run(
      async (tx: DBTransaction) => {
        const existing = await this.users.findByEmail(dto.email);
        
        if (!dto.roleId) {
          throw new ConflictException('Role is required');
        }
        const role = await this.RoleRepository.findById(dto.roleId);

        if (!role) {
          throw new ConflictException('Role does not exist');
        }

        if (existing) {
          throw new ConflictException('Email already in use');
        }
        const tenant = await this.tenants.createTenantTx(tx, {
          name: dto.organizationName,
          slug: slugify(dto.organizationName),
        });

        const passwordHash = await this.passwordService.hash(dto.password);

        const user = await this.users.createUserTx(tx, {
          email: dto.email,
          passwordHash,
          tenantId: tenant.id,
          roleId: role.id,
        });
        return { user, tenant };
      },
      {
        retries: 3,
        baseDelayMs: 200,
      },
    );
  }
}
