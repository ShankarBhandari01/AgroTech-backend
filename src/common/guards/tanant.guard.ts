import {
  CanActivate,
  ExecutionContext,
  ForbiddenException,
  Injectable,
} from '@nestjs/common';
import { RequestContextService } from '../../infrastructure/context/request-context.service';

@Injectable()
export class TenantGuard implements CanActivate {
  constructor(private readonly context: RequestContextService) {}
  canActivate(): boolean {
    const user = this.context.getUser();

    if (!user?.tenantId) {
      throw new ForbiddenException('Tenant missing');
    }

    this.context.setTenantId(user.tenantId);

    return true;
  }
}
