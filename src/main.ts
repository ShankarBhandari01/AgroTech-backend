import { startTelemetry } from './infrastructure/observability/telemetry.bootstrap';
import { NestFactory } from '@nestjs/core';
import { AppModule } from './app.module';
import { initRequestContext } from './common/utils/request-context.util';
import { RequestContextService } from './common/request-context/request-context.service';
import {
  FastifyAdapter,
  NestFastifyApplication,
} from '@nestjs/platform-fastify';

import { ValidationPipe } from '@nestjs/common';
import { Logger } from 'nestjs-pino';

import cookie from '@fastify/cookie';
import helmet from '@fastify/helmet';
import csrf from '@fastify/csrf-protection';
import secureSession from '@fastify/secure-session';
import rateLimit from '@fastify/rate-limit';

import { SwaggerModule, DocumentBuilder } from '@nestjs/swagger';
import { DrizzleService } from './infrastructure/database/drizzle.service';
import { seedMainFunction } from './infrastructure/database/seeds/seed';

async function bootstrap() {
  console.log('Node Environment: ', process.env.NODE_ENV);
  await startTelemetry();
  const app = await NestFactory.create<NestFastifyApplication>(
    AppModule,
    new FastifyAdapter({
      trustProxy: true,
      bodyLimit: 1024 * 1024,
    }),
  );

  app.enableShutdownHooks();
  app.useLogger(app.get(Logger));
  app.setGlobalPrefix('api/v1');
  app.useGlobalPipes(
    new ValidationPipe({
      whitelist: true,
      forbidNonWhitelisted: true,
      transform: true,
      transformOptions: {
        enableImplicitConversion: true,
      },
    }),
  );

  app.enableCors({
    origin: [
      'http://localhost:3000',
      'http://localhost:3001',
      'https://agro-tech-frontend-fawn.vercel.app',
    ],
    credentials: true,
    methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS', 'HEAD'],
  });

  await app.register(helmet as any, {
    contentSecurityPolicy: process.env.NODE_ENV === 'production' ? true : false,
  });

  await app.register(rateLimit as any, {
    global: true,
    max: 100,
    timeWindow: 60 * 1000,
    errorResponseBuilder: () => ({
      statusCode: 429,
      message: 'Too many requests',
    }),
  });
  await app.register(cookie as any);

  await app.register(secureSession as any, {
    key: Buffer.from(process.env.SESSION_KEY!, 'hex'),
    cookie: {
      path: '/',
      httpOnly: true,
      secure: process.env.NODE_ENV === 'production',
      sameSite: 'lax',
    },
  });

  await app.register(csrf as any, {
    sessionPlugin: '@fastify/secure-session',
  });

  if (process.env.NODE_ENV !== 'production') {
    const config = new DocumentBuilder()
      .setTitle('FarmerXential SaaS API')
      .setDescription('API Docs')
      .setVersion('1.0')
      .addBearerAuth()
      .build();

    const document = SwaggerModule.createDocument(app, config);

    SwaggerModule.setup('docs', app, document);
  }
  await app.init();
  const fastify = app.getHttpAdapter().getInstance();
  const context = app.get(RequestContextService);
  // setup seeds
  const databaseService = app.get(DrizzleService);
  await seedMainFunction(databaseService);

  fastify.addHook('onRequest', (req, reply, done) => {
    initRequestContext({
      req,
      context,
      done,
    });
  });
  
  await app.listen(process.env.PORT ?? 3000, '0.0.0.0');
}

bootstrap().catch((err) => {
  console.error('Error starting application', err);
  process.exit(1);
});
