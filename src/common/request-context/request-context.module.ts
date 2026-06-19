import { Global, Module, OnModuleInit } from '@nestjs/common';
import { RequestContextService } from './request-context.service';
import { ctx } from './request-context';

@Global()
@Module({
  providers: [RequestContextService],
  exports: [RequestContextService],
})
export class RequestContextModule implements OnModuleInit {
  constructor(private readonly service: RequestContextService) {}

  onModuleInit() {
    ctx.bind(this.service);
  }
}
