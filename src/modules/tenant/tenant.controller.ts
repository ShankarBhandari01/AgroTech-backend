import {
  Body,
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Query,
  Req,
  Res,
  UseGuards,
} from '@nestjs/common';
import { TenantService } from './tenant.service';

import { RegisterTenantDto } from './dto/tenant.dto';
import { createResponse } from '../../common/utils/api-response-helper';
@Controller('/tenant')
export class TenantController {
  constructor(private readonly tenantService: TenantService) {}

  @Get()
  async getTenantInfo(@Query('id') tenantId: string) {
    const tenant = await this.tenantService.getTenantById(tenantId);
    return {
      tenant,
    };
  }

  @Post('/create')
  @HttpCode(HttpStatus.CREATED)
  async createTenant(@Body() dto: RegisterTenantDto) {
    const result = await this.tenantService.createTenant(dto);
    return createResponse(result);
  }
}
