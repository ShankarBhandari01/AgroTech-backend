import { MiddlewareConsumer, Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { AuthModule } from './modules/auth/auth.module';
import { DrizzleModule } from './infrastructure/database/drizzle.module';
import { APP_FILTER, APP_GUARD } from '@nestjs/core/constants';
import { JwtAuthGuard } from './common/guards/auth.guard';
import { TenantModule } from './modules/tenant/tenant.module';
import { LoggerModule } from './infrastructure/logger/logger.module';
import { RedisModule } from './infrastructure/cache/redis.module';
import envConfig from './infrastructure/config/env.config';
import { AiModule } from './modules/ai/ai.module';
import { BullmqModule } from './infrastructure/bullmq/bullmq.module';
import { WorkerModule } from './modules/workers/worker.module';
import { TelemetryModule } from './infrastructure/observability/telemetry.module';
import { AllExceptionsFilter } from './common/custom exceptions/AllExceptionsFilter';
import { AgentModule } from './modules/field-agents/agent.module';
import { RequestContextService } from './context/request-context.service';
import { RequestContextMiddleware } from './context/request-context.middleware';

@Module({
  imports: [
    ConfigModule.forRoot({
      isGlobal: true,
      load: [envConfig],
    }),
    AuthModule,
    TenantModule,
    DrizzleModule,
    LoggerModule,
    RedisModule,
    AiModule,
    BullmqModule,
    WorkerModule,
    TelemetryModule,
    AgentModule,
  ],
  providers: [
    {
      provide: APP_GUARD,
      useClass: JwtAuthGuard,
    },
    {
      provide: APP_FILTER,
      useClass: AllExceptionsFilter,
    },
    RequestContextService,
  ],
})
export class AppModule {
  configure(consumer: MiddlewareConsumer) {
    consumer.apply(RequestContextMiddleware).forRoutes('*');
  }
}
