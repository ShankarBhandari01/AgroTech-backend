import {
  Body,
  Controller,
  Get,
  Param,
  Post,
  Query,
  Req,
  Res,
  UseGuards,
} from '@nestjs/common';
import { TenantService } from './tenant.service';
import { Public } from '../../common/decorators/roles.decorator';
import { TenantDTO } from './dto/tenant.dto';

import type { FastifyReply } from 'fastify';
@Controller('/tenant')
export class TenantController {
  constructor(private readonly tenantService: TenantService) {}

  @Public()
  @Get()
  async getTenantInfo(@Query('id') tenantId: string) {
    const tenant = await this.tenantService.getTenantById(tenantId);
    return {
      tenant,
    };
  }

  @Post('/create')
  async createTenant(
    @Body() dto: TenantDTO,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    const result = await this.tenantService.createTenant(dto.name);
    response.send(result);
  }
}
