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
import { DataCollectorDto } from './dto/dto.agent.data.collector';
import type { FastifyReply } from 'fastify';

@Controller('agents')
export class AgentController {
  constructor(private readonly agentService: AgentService) {}

  @HttpCode(HttpStatus.OK)
  @Get()
  async getAgents() {
    // Logic to get agents can be implemented here
  }
  
  @HttpCode(HttpStatus.CREATED)
  @Post()
  async createAgent(
    @Body() dataCollectorDto: DataCollectorDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const agent = await this.agentService.createAgent(dataCollectorDto);
    return response.send(agent);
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
