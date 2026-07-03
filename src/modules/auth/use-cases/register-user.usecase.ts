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
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { ctx } from '../../../common/request-context/request-context';
import { tenants } from '../../../infrastructure/database/schema/tenant.schema';
import validator from 'validator';
import { User } from '../../../common/types/user-type';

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
        if (existing) {
          throw new ConflictException('Email already in use');
        }

        if (!dto.roleId) {
          throw new ConflictException('Role is required');
        }
        let role: any;
        if (validator.isUUID(dto.roleId)) {
          role = await this.RoleRepository.findRoleById(dto.roleId);
        } else {
          role = await this.RoleRepository.findByName(dto.roleId);
        }

        if (!role) {
          throw new ConflictException('Role does not exist');
        }

        // check mobile number
        const phone_user = await this.users.findUserByPhoneNumber(dto.phone);
        if (phone_user) {
          throw new ConflictException('Phone number is already in use !!');
        }
        const passwordHash = await this.passwordService.hash(dto.password);

        // const tenantid = this.context.getStore().tenantId;
        const tenant = await this.tenants.findById(role.tenantId);

        const user = await this.users.createUserTx(tx, {
          firstName: dto.firstName,
          lastName: dto.lastName,
          address: dto.address,
          email: dto.email.toLocaleLowerCase(),
          phone: dto.phone,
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
