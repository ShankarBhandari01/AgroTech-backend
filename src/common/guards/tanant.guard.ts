import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { RequestContextService } from '../request-context/request-context.service';

@Injectable()
export class TenantGuard implements CanActivate {
  constructor(private readonly context: RequestContextService) {}
  canActivate(context: ExecutionContext): boolean {
    let tenants = this.context.getStore().tenantId;
    let slug = this.context.getStore().tenantSlug;

    if (!tenants && !slug) {
      throw new ForbiddenException('Tenant missing');
    }

    return true;
  }
}
