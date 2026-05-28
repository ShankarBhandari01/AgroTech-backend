import { Module } from '@nestjs/common';
import { ConfigModule } from '@nestjs/config';
import { AuthModule } from './modules/auth/auth.module';
import { DrizzleModule } from './infrastructure/database/drizzle.module';
import { APP_GUARD } from '@nestjs/core/constants';
import { JwtAuthGuard } from './common/guards/auth.guard';
import { TenantModule } from './modules/tenant/tenant.module';
import { LoggerModule } from './infrastructure/logger/logger.module';
import { RedisModule } from './infrastructure/cache/redis.module';
import envConfig from './infrastructure/config/env.config';
import { AiModule } from './modules/ai/ai.module';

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
  ],
  providers: [
    {
      provide: APP_GUARD,
      useClass: JwtAuthGuard,
    },
  ],
})
export class AppModule {}
