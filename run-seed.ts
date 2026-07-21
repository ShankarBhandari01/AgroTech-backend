import { NestFactory } from '@nestjs/core';
import { AppModule } from './src/app.module';
import { DrizzleService } from './src/infrastructure/database/drizzle.service';
import { seedMainFunction } from './src/infrastructure/database/seeds/seed';

async function bootstrap() {
  const app = await NestFactory.createApplicationContext(AppModule);
  const dbService = app.get(DrizzleService);
  await seedMainFunction(dbService);
  await app.close();
}

bootstrap()
  .then(() => console.log('Seeding complete!'))
  .catch((err) => {
    console.error('Seeding failed:', err);
    process.exit(1);
  });
