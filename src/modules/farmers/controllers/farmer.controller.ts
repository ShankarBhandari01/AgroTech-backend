import {
  Controller,
  Get,
  Post,
  HttpStatus,
  HttpCode,
  Res,
  Body,
  Param,
  Put,
  Delete,
} from '@nestjs/common';
import { FarmerService } from '../service/farmer.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { CreateFarmerDto } from '../dto/create.farmer.dto';

@Controller('farmers')
export class FarmerController {
  constructor(
    private readonly farmerService: FarmerService,
    private readonly logger: LoggerService,
  ) {}

  @Post()
  async createFarmer(@Body() farmerDto: CreateFarmerDto) {
    this.logger.info('Creating a new farmer', { farmerDto });
    return this.farmerService.createFarmer(farmerDto);
  }

  @Get(':id')
  async getFarmerById(@Param('id') id: string) {
    this.logger.info(`Fetching farmer with ID: ${id}`);
    return this.farmerService.getFarmerById(id);
  }

  @Put(':id')
  async updateFarmer(
    @Param('id') id: string,
    @Body() updateFarmerDto: CreateFarmerDto,
  ) {
    this.logger.info(`Updating farmer with ID: ${id}`, { updateFarmerDto });
    return this.farmerService.updateFarmer(id, updateFarmerDto);
  }

  @Delete(':id')
  async deleteFarmer(@Param('id') id: string) {
    this.logger.info(`Deleting farmer with ID: ${id}`);
    return this.farmerService.deleteFarmer(id);
  }
}
