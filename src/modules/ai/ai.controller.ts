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

import { PredictDto } from './dto/predict.dto';
import { Public } from '../../common/decorators/roles.decorator';
import { PredictUseCase } from './use-cases/predict.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import type { FastifyReply } from 'fastify';

@Controller('ai')
export class AiController {
  constructor(
    private readonly predictUseCase: PredictUseCase,
    private readonly logger: LoggerService,
  ) {}
  @HttpCode(HttpStatus.CREATED)
  @Public()
  @Post('predict')
  async predict(
    @Body() dto: PredictDto,
    @Res({ passthrough: true }) response: FastifyReply,
  ) {
    try {
      const job = await this.predictUseCase.enqueuePrediction(dto);

      response.send({
        jobId: job.id,
        status: 'queued',
      });
    } catch (error) {
      this.logger.error('AI prediction error:', error);
      throw new Error('Failed to get prediction from AI service');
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
      const status = await this.predictUseCase.getPredictionStatus(jobId);

      response.send({
        jobId,
        status,
      });
    } catch (error) {
      this.logger.error('Error fetching prediction status:', error);
      throw new Error('Failed to fetch prediction status');
    }
  }
}
