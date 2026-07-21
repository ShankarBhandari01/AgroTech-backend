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
import { JwtAuthGuard } from '../../common/guards/auth.guard';
import { RolesGuard } from '../../common/guards/roles.guard';
import { Roles } from '../../common/decorators/roles.decorator';
import { RoleEnum } from '../../common/enums/role.enum';
import { Patch } from '@nestjs/common';
import { UpdateTenantSettingsDto } from './dto/settings.dto';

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

  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Get('/settings')
  @HttpCode(HttpStatus.OK)
  async getTenantSettings(@Req() req: any) {
    const tenantId = req.user.tenantId;
    const settings = await this.tenantService.getTenantSettings(tenantId);
    return createResponse(settings, 'Tenant settings retrieved successfully');
  }

  @UseGuards(JwtAuthGuard, RolesGuard)
  @Roles(RoleEnum.ADMIN, RoleEnum.SUPER_ADMIN, RoleEnum.OWNER)
  @Patch('/settings')
  @HttpCode(HttpStatus.OK)
  async upsertTenantSettings(@Req() req: any, @Body() data: UpdateTenantSettingsDto) {
    const tenantId = req.user.tenantId;
    const settings = await this.tenantService.upsertTenantSettings(tenantId, data);
    return createResponse(settings, 'Tenant settings updated successfully');
  }
}
