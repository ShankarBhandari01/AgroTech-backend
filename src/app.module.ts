import { MiddlewareConsumer, Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { AuthModule } from './modules/auth/auth.module';
import { DrizzleModule } from './infrastructure/database/drizzle.module';
import { APP_FILTER, APP_GUARD, APP_INTERCEPTOR } from '@nestjs/core/constants';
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
import { JwtStrategy } from './common/strategies/jwt.strategy';
import { TenantGuard } from './common/guards/tanant.guard';
import { RolesGuard } from './common/guards/roles.guard';
import { LoggingInterceptor } from './common/interceptors/logging.interceptor';
import { RequestContextMiddleware } from './common/request-context/request-context.middleware';
import { RequestContextService } from './common/request-context/request-context.service';
import { RequestContextModule } from './common/request-context/request-context.module';

@Module({
  imports: [
    ConfigModule.forRoot({
      isGlobal: true,
      load: [envConfig],
    }),
    RequestContextModule,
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
  // globle
  providers: [
    {
      provide: APP_INTERCEPTOR,
      useClass: LoggingInterceptor,
    },
    {
      // every request will go through jwt token gaurd
      provide: APP_GUARD,
      useClass: JwtAuthGuard,
    },
    {
      provide: APP_FILTER,
      useClass: AllExceptionsFilter,
    },
  ],
})
export class AppModule {
  /* onfigure(consumer: MiddlewareConsumer) {
    consumer.apply(RequestContextMiddleware).forRoutes('*');
  } */
}
