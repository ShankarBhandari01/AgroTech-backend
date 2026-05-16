import {
  Body,
  Controller,
  Get,
  Post,
  Req,
  Res,
  UseGuards,
} from '@nestjs/common';
import { TenantService } from './tenant.service';
import { Public } from '../../common/decorators/roles.decorator';

@Controller('/tenant')
export class TenantController {
  constructor(private readonly tenantService: TenantService) {}

  @Public()
  @Get()
  async getTenantInfo() {
    const tenant = await this.tenantService.getTenantById(null);
    return {
      tenant,
    };
  }
}
