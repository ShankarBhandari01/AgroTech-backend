import { HttpStatus, Injectable } from '@nestjs/common';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { DataCollectorDto } from '../dto/dto.agent.data.collector';
import { AgentRepository } from '../repository/agent.repository';
import { RoleRepository } from '../../auth/repository/role.repository';
import { PasswordService } from '../../../common/utils/password.util';
import { Exception } from 'bullmq';
import { AppException } from '../../../common/custom exceptions/AppException';

@Injectable()
export class AgentUseCase {
  constructor(
    private readonly passwordService: PasswordService,
    private readonly agentRepository: AgentRepository,
    private readonly logger: LoggerService,
  ) {}
  async execute(dataCollectorDto: DataCollectorDto): Promise<any> {
    try {
      const role = await this.agentRepository.findRoleById(
        dataCollectorDto.roleId,
      );
      if (!role) {
        throw new Exception('Role not found');
      }
      const hashpassword = await this.passwordService.hash(
        dataCollectorDto.password,
      );
      dataCollectorDto.password = hashpassword;
      const savedAgent =
        await this.agentRepository.createAgent(dataCollectorDto);
      return savedAgent;
    } catch (error:Error) {
      throw new AppException(
        'Service now available right now',
        error.message,
        HttpStatus.INTERNAL_SERVER_ERROR,
      );
    }
  }
}
