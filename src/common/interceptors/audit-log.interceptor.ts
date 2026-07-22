import {
  Injectable,
  NestInterceptor,
  ExecutionContext,
  CallHandler,
  SetMetadata,
} from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { Observable } from 'rxjs';
import { tap } from 'rxjs/operators';
import { AuditLogService } from '../../modules/audit/service/audit-log.service';

export const AUDIT_LOG_METADATA_KEY = 'audit_log_metadata';

export interface AuditLogOptions {
  action: string;
  resource: string;
  featureKey?: string;
}

export const AuditLog = (options: AuditLogOptions) =>
  SetMetadata(AUDIT_LOG_METADATA_KEY, options);

@Injectable()
export class AuditLogInterceptor implements NestInterceptor {
  constructor(
    private readonly reflector: Reflector,
    private readonly auditLogService: AuditLogService,
  ) {}

  intercept(context: ExecutionContext, next: CallHandler): Observable<any> {
    const options = this.reflector.get<AuditLogOptions>(
      AUDIT_LOG_METADATA_KEY,
      context.getHandler(),
    );

    if (!options) {
      return next.handle();
    }

    const req = context.switchToHttp().getRequest();
    const userAgent = req.headers['user-agent'];
    const ipAddress = req.ip || req.connection?.remoteAddress;

    return next.handle().pipe(
      tap({
        next: (result) => {
          try {
            // Extract resourceId if present in params or returned object
            const resourceId = req.params?.id || result?.id || result?.data?.id;

            this.auditLogService.log({
              action: options.action,
              resource: options.resource,
              featureKey: options.featureKey,
              resourceId: resourceId ? String(resourceId) : undefined,
              status: 'SUCCESS',
              ipAddress,
              userAgent,
            });
          } catch (err) {
            // Audit logging best effort
          }
        },
        error: (error) => {
          try {
            this.auditLogService.log({
              action: options.action,
              resource: options.resource,
              featureKey: options.featureKey,
              details: { error: error.message },
              status: 'FAILURE',
              ipAddress,
              userAgent,
            });
          } catch (err) {
            // Audit logging best effort
          }
        },
      }),
    );
  }
}
