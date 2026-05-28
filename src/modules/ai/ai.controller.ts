import { Body, Controller, Post } from '@nestjs/common';

import { AiService } from './ai.service';

import { PredictDto } from './dto/predict.dto';
import { Public } from '../../common/decorators/roles.decorator';

@Controller('ai')
export class AiController {
  constructor(private readonly aiService: AiService) {}

  @Public()
  @Post('predict')
  async predict(@Body() dto: PredictDto) {
    try {
      return this.aiService.predict(dto);
    } catch (error) {

      console.error('AI prediction error:', error);
      throw new Error('Failed to get prediction from AI service');
    }
  }
}
