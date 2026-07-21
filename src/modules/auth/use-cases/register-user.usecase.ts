import {
  Injectable,
  ConflictException,
  NotFoundException,
} from '@nestjs/common';

import { TransactionService } from '../../../infrastructure/database/transaction.service';
import { UserRepository } from '../repository/user.repository';
import { TenantRepository } from '../../tenant/repository/tenant.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { DBTransaction } from '../../../infrastructure/database/types/database.types';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { RegisterDto } from '../../../common/dto/register.dto';
import { RoleRepository } from '../repository/role.repository';
import { RequestContextService } from '../../../common/request-context/request-context.service';
import { Trace } from '../../../common/decorators/trace.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';
import { CreateFarmerDto } from '../../farmers/dto/create.farmer.dto';
import { CreateExtensionWorkerDto } from '../../extensionAgents/dto/extension.worker.create.dto';
import { eq } from 'drizzle-orm';
import { farmersProfiles } from '../../../infrastructure/database/schemas/users/farmer.schema';
import { PredictionProducer } from '../../workers/prediction.producer';
@Injectable()
export class RegisterUserUseCase {
  constructor(
    private readonly RoleRepository: RoleRepository,
    private readonly userRepository: UserRepository,
    private readonly tenants: TenantRepository,
    private readonly transaction: TransactionService,
    private readonly passwordService: PasswordService,
    private readonly logger: LoggerService,
    private readonly ctx: RequestContextService,
    private readonly predictionProducer: PredictionProducer,
  ) {}

  @Trace('RegisterUserUseCase.RegisterDto')
  async execute(dto: RegisterDto<any>) {
    return this.transaction.run(
      async (tx: DBTransaction) => {
        this.logger.info('User registeration requested');
        let tenantid = this.ctx.getStore().tenantId;
        const tenantSlug = this.ctx.getStore().tenantSlug;
        
        let ifTenants;
        if (tenantid) {
          ifTenants = await this.tenants.findById(tenantid);
        } else if (tenantSlug) {
          ifTenants = await this.tenants.findTenantsBySlug(tenantSlug);
          if (ifTenants) {
            tenantid = ifTenants.id;
          }
        }
        
        if (!ifTenants || !tenantid) {
          throw new NotFoundException('Tenant not found.');
        }
        
        const existing = await this.userRepository.findByEmail(
          dto.email,
          tenantid,
        );
        if (existing) {
          throw new ConflictException('Email already in use');
        }
        // check mobile number
        const phone_user = await this.userRepository.findUserByPhoneNumber(
          dto.phone,
          tenantid,
        );
        if (phone_user) {
          throw new ConflictException('Phone number is already in use !!');
        }
        const hash = await this.passwordService.hash(dto.password);
        const user = await this.userRepository.createUserTx(tx, {
          firstName: dto.firstName,
          lastName: dto.lastName,
          address: dto.address,
          email: dto.email.toLocaleLowerCase(),
          phone: dto.phone,
          passwordHash: hash,
          tenantId: tenantid,
          createdBy: this.ctx.getStore()?.userId || null,
        } as any);

        if (dto.roles) {
          await this.RoleRepository.assignRolesTx(tx, user.id, dto.roles);
          if (dto.userProfile) {
            for (const role of dto.roles) {
              switch (role) {
                case RoleEnum.FARMER:
                  let autoApprove = false;
                  const settings = await this.tenants.getTenantSettings(tenantid);
                  autoApprove = settings?.autoApproveFarmers ?? false;

                  await this.userRepository.createProfileTx(
                    tx,
                    {
                      userId: user.id,
                      ...(dto.userProfile as CreateFarmerDto),
                      verificationStatus: autoApprove ? 'APPROVED' : 'PENDING',
                    },
                    RoleEnum.FARMER,
                  );
                  // Enqueue prediction job asynchronously through MQ
                  await this.predictionProducer.enqueuePrediction({ farmerId: user.id }).catch(error => {
                    this.logger.error(`Failed to enqueue vulnerability prediction for farmer ${user.id}:`, error);
                  });
                  break;

                case RoleEnum.EXTENSION_WORKER:
                  await this.userRepository.createProfileTx(
                    tx,
                    {
                      userId: user.id,
                      ...(dto.userProfile as CreateExtensionWorkerDto),
                    },
                    RoleEnum.EXTENSION_WORKER,
                  );
                  break;

                case 'OFFICE_USER':
                  await this.userRepository.createProfileTx(
                    tx,
                    {
                      userId: user.id,
                      ...dto.userProfile,
                    },
                    RoleEnum.OFFICE_USER,
                  );
                  break;
              }
            }
          }
        }
        const { passwordHash, ...safeUser } = user;
        return safeUser;
      },
      {
        retries: 3,
        baseDelayMs: 200,
      },
    );
  }
}
