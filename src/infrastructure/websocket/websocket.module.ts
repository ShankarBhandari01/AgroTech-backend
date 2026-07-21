import { Module } from '@nestjs/common';
import { AppGateway } from './app.gateway';
import { AuthModule } from '../../modules/auth/auth.module';
import { LoggerService } from '../logger/logger.service';
import { PredictionModule } from '../../modules/machine-learning/prediction.module';

@Module({
  imports: [AuthModule, PredictionModule],
  providers: [AppGateway, LoggerService],
  exports: [AppGateway],
})
export class WebsocketModule {}
