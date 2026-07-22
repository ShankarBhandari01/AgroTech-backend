import { Module } from '@nestjs/common';
import { AuthModule } from '../auth/auth.module';
import { RolesController } from './controller/roles.controller';
import { RolesService } from './service/roles.service';
import { SysController } from '../system health/controllers/sys.controler';

@Module({
  imports: [AuthModule],
  controllers: [RolesController, SysController],
  providers: [RolesService],
  exports: [RolesService],
})
export class RolesModule {}
