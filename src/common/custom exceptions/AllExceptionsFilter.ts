import {
  ArgumentsHost,
  Catch,
  ExceptionFilter,
  HttpException,
  HttpStatus,
} from '@nestjs/common';
import { FastifyReply } from 'fastify';

@Catch()
export class AllExceptionsFilter implements ExceptionFilter {
  catch(exception: unknown, host: ArgumentsHost) {
    console.error('AllExceptionsFilter caught:', exception);
    const ctx = host.switchToHttp();
    const response = ctx.getResponse<FastifyReply>();

    let status = HttpStatus.INTERNAL_SERVER_ERROR;

    let message = 'Internal server error';
    let type = 'InternalServerError';
    let details: any;

    if (exception instanceof HttpException) {
      status = exception.getStatus();

      const res = exception.getResponse();

      if (typeof res === 'string') {
        message = res;
      } else {
        details = res;

        message =
          (res as any).message instanceof Array
            ? 'Validation failed'
            : ((res as any).message ?? message);

        type = (res as any).error ?? type;
      }
    } else if (exception instanceof Error) {
      status = (exception as any).statusCode || status;
      message = exception.message;
      type = exception.name;
      if (status === 429) {
        type = 'RateLimitException';
      }
    } else if (typeof exception === 'object' && exception !== null && 'statusCode' in exception) {
      status = (exception as any).statusCode;
      message = (exception as any).message || message;
      type = (exception as any).error || 'RateLimitException';
    }

    response.status(status).send({
      success: false,
      message,
      error: {
        code: status,
        type,
        details,
      },
      timestamp: new Date().toISOString(),
    });
  }
}
