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
  Query,
} from '@nestjs/common';
import { FarmerService } from '../service/farmer.service';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import { CreateFarmerDto } from '../dto/create.farmer.dto';
import type { FastifyReply } from 'fastify';
import { Quando } from 'next/font/google';

@Controller('farmers')
export class FarmerController {
  constructor(
    private readonly farmerService: FarmerService,
    private readonly logger: LoggerService,
  ) {}

  @Post()
  @HttpCode(HttpStatus.CREATED)
  async createFarmer(
    @Body() farmerDto: CreateFarmerDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info('Creating a new farmer', { farmerDto });
    response.send(await this.farmerService.createFarmer(farmerDto));
  }
  @Post('/all')
  @HttpCode(HttpStatus.CREATED)
  async createFarmersList(
    @Body() farmersDtos: CreateFarmerDto[],
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info('Creating a list of farmers', { farmersDtos });
    response.send(await this.farmerService.createFarmersList(farmersDtos));
  }

  @Get()
  @HttpCode(HttpStatus.OK)
  async getAllFarmers(
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info('Fetching all farmers');
    response.send(await this.farmerService.getAllFarmers());
  }

  @Get('/pagination')
  @HttpCode(HttpStatus.OK)
  async getAllFarmersWithPagination(
    @Res({ passthrough: true }) response: FastifyReply,
    @Query('limit') limit: number,
    @Query('page') page: number,
  ): Promise<void> {
    this.logger.info(
      `Fetching farmers with pagination - Page: ${page}, Limit: ${limit}`,
    );
    response.send(
      await this.farmerService.getAllFarmersWithPagination(page, limit),
    );
  }

  @Get(':id')
  @HttpCode(HttpStatus.OK)
  async getFarmerById(
    @Param('id') id: string,
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info(`Fetching farmer with ID: ${id}`);
    response.send(await this.farmerService.getFarmerById(id));
  }

  @Put(':id')
  @HttpCode(HttpStatus.OK)
  async updateFarmer(
    @Param('id') id: string,
    @Body() updateFarmerDto: CreateFarmerDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info(`Updating farmer with ID: ${id}`, { updateFarmerDto });
    response.send(await this.farmerService.updateFarmer(id, updateFarmerDto));
  }

  @Delete(':id')
  @HttpCode(HttpStatus.OK)
  async deleteFarmer(
    @Param('id') id: string,
    @Res({ passthrough: true }) response: FastifyReply,
  ): Promise<void> {
    this.logger.info(`Deleting farmer with ID: ${id}`);
    response.send(await this.farmerService.deleteFarmer(id));
  }
}
