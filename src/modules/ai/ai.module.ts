import { HttpModule } from '@nestjs/axios';
import { AiService } from './ai.service';
import { AiController } from './ai.controller';
import { AiClient } from './clients/ai.client';
import { Module } from '@nestjs/common';
import { LoggerService } from '../../infrastructure/logger/logger.service';

@Module({
  imports: [
    HttpModule.register({
      timeout: 10000,
      maxRedirects: 3,
    }),
  ],

  controllers: [AiController],

  providers: [AiService, AiClient, LoggerService],

  exports: [AiService],
})
export class AiModule {}
