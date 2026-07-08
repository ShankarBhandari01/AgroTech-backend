import { ConflictException, Injectable } from '@nestjs/common';
import { RegisterTenantDto, TenantType } from '../dto/tenant.dto';
import { slugify } from '../../../common/utils/slugify.util';
import { TenantRepository } from '../repository/tenant.repository';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { TransactionService } from '../../../infrastructure/database/transaction.service';
import { DBTransaction } from '../../../infrastructure/database/types/database.types';
import { PasswordService } from '../../../common/utils/password.util';
import { RoleEnum } from '../../../common/enums/role.enum';

@Injectable()
export class TenantUsecase {
  constructor(
    private readonly transaction: TransactionService,
    private readonly logger: LoggerService,
    private readonly tenantRepository: TenantRepository,
    private readonly passwordService: PasswordService,
  ) {}

  async execute(dto: RegisterTenantDto) {
    return this.transaction.run(async (tx: DBTransaction) => {
      const slug = slugify(dto.name);

      // create tenant
      const newTenant = {
        name: dto.name,
        slug: slug.trim().toLowerCase(),
        type: dto.type ? dto.type : TenantType.COMPANY,
      };

      const existingTenant =
        await this.tenantRepository.findTenantsBySlug(slug);

      if (existingTenant) {
        throw new ConflictException('Tenant already exists');
      }

      const tenant = await this.tenantRepository.createTenantTx(tx, newTenant);
      const hashPassword = await this.passwordService.hash(dto.password);

      // Create owner user
      const buildUser = {
        tenantId: tenant.id,
        firstName: dto.firstName,
        lastName: dto.lastName,
        email: dto.ownerEmail,
        phone: dto.ownerPhone,
        passwordHash: hashPassword,
        address: dto.address ? '' : '',
      };
      const user = await this.tenantRepository.createUserTx(tx, buildUser);
     
      // remove password from the object
      const { passwordHash, ...saveUser } = user;

      //Assign OWNER role
      await this.tenantRepository.assignRolesTx(tx, user.id, [RoleEnum.OWNER]);
      this.logger.info(`Tenants Create,slug:${slug}`);

      return {
        tenant,
        saveUser,
      };
    });
  }
}
