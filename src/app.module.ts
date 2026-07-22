import { Module } from '@nestjs/common';
import { EventEmitterModule } from '@nestjs/event-emitter';
import { ConfigModule } from '@nestjs/config';
import { AuthModule } from './modules/auth/auth.module';
import { DrizzleModule } from './infrastructure/database/drizzle.module';
import { APP_FILTER, APP_GUARD, APP_INTERCEPTOR } from '@nestjs/core/constants';
import { JwtAuthGuard } from './common/guards/auth.guard';
import { TenantModule } from './modules/tenant/tenant.module';
import { LoggerModule } from './infrastructure/logger/logger.module';
import { RedisModule } from './infrastructure/cache/redis.module';
import envConfig from './infrastructure/config/env.config';
import { PredictionModule } from './modules/machine-learning/prediction.module';
import { BullmqModule } from './infrastructure/bullmq/bullmq.module';
import { WorkerModule } from './modules/workers/worker.module';
import { ScheduleModule } from '@nestjs/schedule';
import { TelemetryModule } from './infrastructure/observability/telemetry.module';
import { AllExceptionsFilter } from './common/custom exceptions/AllExceptionsFilter';
import { TraceInterceptor } from './common/interceptors/open-telemetry-trace.Interceptor';
import { RequestContextModule } from './common/request-context/request-context.module';
import { DashboardModule } from './modules/dashboard/dashboard.module';
import { FarmerModule } from './modules/farmers/farmer.module';
import { HttpModuleLocal } from './infrastructure/http/http.module';
import { IntegrationModule } from './integrations/integration.module';
import { WeatherModule } from './modules/weather/weather.module';
import { ExtensionWorkerModule } from './modules/extensionAgents/ExtensionWorker.module';
import { WebsocketModule } from './infrastructure/websocket/websocket.module';
import { UsersModule } from './modules/users/users.module';
import { RolesModule } from './modules/roles/roles.module';
import { AuditModule } from './modules/audit/audit.module';

@Module({
  imports: [
    EventEmitterModule.forRoot(),
    ConfigModule.forRoot({
      isGlobal: true,
      envFilePath: [`.env.${process.env.NODE_ENV}`, `.env`],
      load: [envConfig],
    }),
    RequestContextModule,
    AuditModule,
    AuthModule,
    TenantModule,
    DrizzleModule,
    LoggerModule,
    RedisModule,
    PredictionModule,
    BullmqModule,
    WorkerModule,
    ScheduleModule.forRoot(),
    TelemetryModule,
    ExtensionWorkerModule,
    DashboardModule,
    UsersModule,
    RolesModule,
    FarmerModule,
    HttpModuleLocal,
    IntegrationModule,
    WeatherModule,
    WebsocketModule,
  ],
  // globle
  providers: [
    {
      provide: APP_INTERCEPTOR,
      useClass: TraceInterceptor,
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
