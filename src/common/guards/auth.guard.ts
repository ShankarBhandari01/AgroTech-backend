import { Injectable, ExecutionContext } from '@nestjs/common';

import { AuthGuard } from '@nestjs/passport';
import { Reflector } from '@nestjs/core';
import { Public } from '../decorators/roles.decorator';
import { RequestContextService } from '../../context/request-context.service';

@Injectable()
export class JwtAuthGuard extends AuthGuard('jwt') {
  constructor(
    private readonly reflector: Reflector,
    private readonly context: RequestContextService,
  ) {
    super();
  }

  canActivate(context: ExecutionContext) {
    const isPublic = this.reflector.getAllAndOverride<boolean>(Public(), [
      context.getHandler(),
      context.getClass(),
    ]);

    if (isPublic) {
      return true; // skip auth
    }

    return super.canActivate(context);
  }
  handleRequest(err, user, info, context: ExecutionContext) {
    const request = context.switchToHttp().getRequest();

    request.user = user;

    //store into Async Context
    const store = this.context.get();
    if (store) {
      store.user = user;
    }

    return user;
  }
}
