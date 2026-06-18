import {
  Injectable,
  ExecutionContext,
  UnauthorizedException,
} from '@nestjs/common';

import { AuthGuard } from '@nestjs/passport';
import { Reflector } from '@nestjs/core';
import { Public } from '../decorators/roles.decorator';
import { RequestContextService } from '../../infrastructure/context/request-context.service';
@Injectable()
export class JwtAuthGuard extends AuthGuard('jwt') {
  constructor(
    private readonly reflector: Reflector,
    private readonly context: RequestContextService,
  ) {
    super();
  }

  async canActivate(context: ExecutionContext) {
    const isPublic = this.reflector.getAllAndOverride<boolean>('isPublic', [
      context.getHandler(),
      context.getClass(),
    ]);

    if (isPublic) {
      return true; // skip auth
    }

    return await super.canActivate(context);
  }
  async handleRequest(err, user, info, context: ExecutionContext) {
    if (!user) {
      throw new UnauthorizedException(info.message);
    }
    const request = context.switchToHttp().getRequest();
    request.user = user;
    this.context.setUser(user);
    return user;
  }
}
