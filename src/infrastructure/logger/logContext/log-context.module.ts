import { Global, Module } from '@nestjs/common';
import { LogContextService } from './log-context.service';

@Global()
@Module({
  providers: [LogContextService],
  exports: [LogContextService],
})
export class LogContextModule {}
