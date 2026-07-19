import {
  Controller,
  Get,
  Post,
  HttpStatus,
  HttpCode,
  Res,
  Body,
  UseGuards,
} from '@nestjs/common';
import { ExtensionWorkerService } from '../services/ExtensionWorker.service';
import type { FastifyReply } from 'fastify';
import { Roles } from '../../../common/decorators/roles.decorator';
import { RoleEnum } from '../../../common/enums/role.enum';
import { Permissions } from '../../../common/decorators/permissions.decorator';
import { Permission } from '../../../shared/constants/permissions.constants';
import { RegisterDto } from '../../../common/dto/register.dto';
import { CreateExtensionWorkerDto } from '../dto/extension.worker.create.dto';
import { PermissionsGuard } from '../../../common/guards/permissions.guard';
import { RolesGuard } from '../../../common/guards/roles.guard';

@Controller('agents')
export class ExtensionWorkerController {
  constructor(private readonly agentService: ExtensionWorkerService) {}

  @HttpCode(HttpStatus.OK)
  @Get()
  async getAgents() {}

  @Permissions(Permission.AGENT_CREATE)
  @Roles(RoleEnum.ADMIN)
  @HttpCode(HttpStatus.CREATED)
  @Post('/create-agent')
  @UseGuards(RolesGuard,PermissionsGuard)
  async createAgent(
    @Body() extensionWorkerAgents: RegisterDto<CreateExtensionWorkerDto>,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const agent = await this.agentService.register(extensionWorkerAgents);
    response.send({
      message: 'Agent created!  ',
      data: agent,
    });
  }

  @HttpCode(HttpStatus.CREATED)
  @Post('update')
  async updateAgent() {
    // Logic to update an existing agent can be implemented here
  }

  @HttpCode(HttpStatus.OK)
  @Post('delete')
  async deleteAgent() {
    // Logic to delete an agent can be implemented here
  }
}
