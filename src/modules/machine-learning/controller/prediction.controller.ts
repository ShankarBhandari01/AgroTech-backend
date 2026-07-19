import {
  Body,
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Res,
  HttpException,
  InternalServerErrorException,
} from '@nestjs/common';

import { Public } from '../../../common/decorators/roles.decorator';
import { PredictUseCase } from '../use-cases/predict.usecase';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import type { FastifyReply } from 'fastify';
import { MLService } from '../../../integrations/ML/ML.client';

@Controller('ml')
export class PredictionController {
  constructor(
    private readonly predictUseCase: PredictUseCase,
    private readonly logger: LoggerService,
    private readonly mlService: MLService,
  ) {}

  @HttpCode(HttpStatus.CREATED)
  @Post('farmers/:farmerId/predict')
  async predict(
    @Param('farmerId') farmerId: string,
    @Body() body: { modelName?: string; modelAlias?: string } = {},
  ) {
    try {
      this.logger.info(`AI prediction request for farmer ${farmerId}`, { body });
      return await this.predictUseCase.execute(farmerId, body.modelName, body.modelAlias);
    } catch (error) {
      this.logger.error('AI prediction error:', error);
      if (error instanceof HttpException) {
        throw error;
      }
      throw new InternalServerErrorException('Failed to initiate prediction job');
    }
  }

  @HttpCode(HttpStatus.OK)
  @Get('predict_status/:jobId')
  async getPredictionStatus(
    @Param('jobId') jobId: string,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    try {
      return await this.predictUseCase.getPredictionStatus(jobId);
    } catch (error) {
      this.logger.error(`Error fetching prediction status for job ${jobId}:`, error);
      if (error instanceof HttpException) {
        throw error;
      }
      throw new InternalServerErrorException('Failed to retrieve prediction status');
    }
  }

  @HttpCode(HttpStatus.OK)
  @Get('crop-health')
  async getCropHealth() {
    try {
      return await this.mlService.getCropHealth();
    } catch (error) {
      this.logger.error('Error fetching crop health:', error);
      if (error instanceof HttpException) {
        throw error;
      }
      throw new InternalServerErrorException('Failed to retrieve crop health data');
    }
  }
}
