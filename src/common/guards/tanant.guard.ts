import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { RequestContextService } from '../request-context/request-context.service';
import { tenants } from '../../infrastructure/database/schema/tenant.schema';

@Injectable()
export class TenantGuard implements CanActivate {
  constructor(private readonly context: RequestContextService) {}
  canActivate(context: ExecutionContext): boolean {
    const tenants = this.context.getStore().tenantId;
    
    if (!tenants) {
      throw new ForbiddenException('Tenant missing');
    }

    return true;
  }
}
