import { Body, Controller, Get, Param, Post } from '@nestjs/common';

import { AiService } from './ai.service';

import { PredictDto } from './dto/predict.dto';
import { Public } from '../../common/decorators/roles.decorator';
import { PredictUseCase } from './use-cases/predict.usecase';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Controller('ai')
export class AiController {
  constructor(
    private readonly predictUseCase: PredictUseCase,
    private readonly logger: LoggerService,
  ) {}

  @Public()
  @Post('predict')
  async predict(@Body() dto: PredictDto) {
    try {
      const job = await this.predictUseCase.enqueuePrediction(dto);

      return {
        jobId: job.id,
        status: 'queued',
      };
    } catch (error) {
      this.logger.error('AI prediction error:', error);
      throw new Error('Failed to get prediction from AI service');
    }
  }
  @Public()
  @Get('predict_status/:jobId')
  async getPredictionStatus(@Param('jobId') jobId: string) {
    try {
      const status = await this.predictUseCase.getPredictionStatus(jobId);
      return {
        jobId,
        status,
      };
    } catch (error) {
      this.logger.error('Error fetching prediction status:', error);
      throw new Error('Failed to fetch prediction status');
    }
  }
}
