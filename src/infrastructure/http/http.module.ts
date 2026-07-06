import { Global, Module } from '@nestjs/common';
import { HttpClientService } from './http-client.service';
import { LoggerService } from '../logger/logger.service';
import { HttpModule } from '@nestjs/axios';
@Global()
@Module({
  imports: [
    HttpModule.register({
      timeout: 10000,
      maxRedirects: 3,
    }),
  ],
  providers: [HttpClientService, LoggerService],
  exports: [HttpClientService],
})
export class HttpModuleLocal {}
