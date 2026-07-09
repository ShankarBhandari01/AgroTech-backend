import {
  Controller,
  Get,
  Post,
  HttpStatus,
  HttpCode,
  Res,
  Body,
} from '@nestjs/common';
import { AgentService } from './agent.service';
import type { FastifyReply } from 'fastify';
import { Roles } from '../../common/decorators/roles.decorator';
import { RoleEnum } from '../../common/enums/role.enum';
import { Permissions } from '../../common/decorators/permissions.decorator';
import { Permission } from '../../shared/constants/permissions.constants';
import { RegisterDto } from '../../common/dto/register.dto';

@Controller('agents')
export class AgentController {
  constructor(private readonly agentService: AgentService) {}

  @HttpCode(HttpStatus.OK)
  @Get()
  async getAgents() {
  }

  @Permissions(Permission.AGENT_CREATE)
  @Roles(RoleEnum.ADMIN)
  @HttpCode(HttpStatus.CREATED)
  @Post('/create-agent')
  async createAgent(
    @Body() agents: RegisterDto<any>,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const agent = await this.agentService.register(agents);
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
