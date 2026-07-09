import {
  Controller,
  Get,
  Post,
  HttpStatus,
  HttpCode,
  Body,
  Param,
  Put,
  Delete,
  Query,
} from '@nestjs/common';
import { FarmerService } from '../service/farmer.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { CreateFarmerDto } from '../dto/create.farmer.dto';
import { ApiResponse } from '../../../common/types/apiResponse';
import { Farmer } from '../dto/farmer.dto';
import { createResponse } from '../../../common/utils/api-response-helper';
import { RegisterDto } from '../../../common/dto/register.dto';

@Controller('farmers')
export class FarmerController {
  constructor(
    private readonly farmerService: FarmerService,
    private readonly logger: LoggerService,
  ) {}

  @Post()
  @HttpCode(HttpStatus.CREATED)
  async createFarmer(
    @Body() farmerDto: RegisterDto<CreateFarmerDto>,
  ): Promise<ApiResponse<Farmer>> {
    this.logger.info('Creating a new farmer', { farmerDto });
    const farmer = await this.farmerService.createFarmer(farmerDto);
    return createResponse(farmer, 'Farmer created successfully');
  }

  @Post('/all')
  @HttpCode(HttpStatus.CREATED)
  async createFarmersList(
    @Body() farmersDtos: RegisterDto<CreateFarmerDto>[],
  ): Promise<ApiResponse<any>> {
    this.logger.info('Creating a list of farmers', { farmersDtos });
    const farmers = await this.farmerService.createFarmersList(farmersDtos);
    return createResponse(farmers, 'Farmers created successfully');
  }

  @Get()
  @HttpCode(HttpStatus.OK)
  async getAllFarmers(): Promise<ApiResponse<Farmer[]>> {
    this.logger.info('Fetching all farmers');
    const farmers = await this.farmerService.getAllFarmers();
    return createResponse(farmers, 'Farmers fetched successfully');
  }

  @Get('/pagination')
  @HttpCode(HttpStatus.OK)
  async getAllFarmersWithPagination(
    @Query('limit') limit: number,
    @Query('page') page: number,
  ): Promise<ApiResponse<Farmer[]>> {
    this.logger.info(
      `Fetching farmers with pagination - Page: ${page}, Limit: ${limit}`,
    );
    const farmers = await this.farmerService.getAllFarmersWithPagination(
      page,
      limit,
    );

    return createResponse(
      farmers.data,
      'Farmers fetched successfully',
      farmers.pagination,
    );
  }

  @Get(':id')
  @HttpCode(HttpStatus.OK)
  async getFarmerById(@Param('id') id: string): Promise<ApiResponse<Farmer>> {
    this.logger.info(`Fetching farmer with ID: ${id}`);
    const farmer = await this.farmerService.getFarmerById(id);
    return createResponse(farmer, 'Farmer fetched successfully');
  }

  @Put(':id')
  @HttpCode(HttpStatus.OK)
  async updateFarmer(
    @Param('id') id: string,
    @Body() updateFarmerDto: CreateFarmerDto,
  ): Promise<ApiResponse<Farmer>> {
    this.logger.info(`Updating farmer with ID: ${id}`, { updateFarmerDto });
    const farmer = await this.farmerService.updateFarmer(id, updateFarmerDto);
    return createResponse(farmer, 'Farmer updated successfully');
  }

  @Delete(':id')
  @HttpCode(HttpStatus.OK)
  async deleteFarmer(@Param('id') id: string): Promise<ApiResponse<boolean>> {
    this.logger.info(`Deleting farmer with ID: ${id}`);
    const result = await this.farmerService.deleteFarmer(id);
    return createResponse(result, 'Farmer deleted successfully');
  }
}
