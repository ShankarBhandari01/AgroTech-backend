import {
  Body,
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Res,
} from '@nestjs/common';

import { Public } from '../../../common/decorators/roles.decorator';
import { PredictUseCase } from '../use-cases/predict.usecase';
import { LoggerService } from '../../../infrastructure/logger/logger.service';
import type { FastifyReply } from 'fastify';

@Controller('ML')
export class PredictionController {
  constructor(
    private readonly predictUseCase: PredictUseCase,
    private readonly logger: LoggerService,
  ) {}
  @HttpCode(HttpStatus.CREATED)
  @Post('farmers/:farmerId/predict')
  async predict(@Param('farmerId') farmerId: string) {
    try {
      return await this.predictUseCase.createPrediction(farmerId);
    } catch (error) {
      this.logger.error('AI prediction error:', error);
      throw error;
    }
  }
  @HttpCode(HttpStatus.OK)
  @Public()
  @Get('predict_status/:jobId')
  async getPredictionStatus(
    @Param('jobId') jobId: string,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    try {
      return await this.predictUseCase.getPredictionStatus(jobId);
    } catch (error) {
      this.logger.error('Error fetching prediction status:', error);
      throw error;
    }
  }
}
