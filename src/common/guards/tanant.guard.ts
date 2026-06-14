import { CanActivate, ExecutionContext, Injectable } from '@nestjs/common';
import { RequestContextService } from '../../context/request-context.service';

@Injectable()
export class TenantGuard implements CanActivate {
  constructor(private readonly context: RequestContextService) {}
  canActivate(context: ExecutionContext): boolean {
    const user = this.context.getUser();

    if (!user?.tenantId) return false;

    return true;
  }
}
