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
    console.error(exception);

    const ctx = host.switchToHttp();
    const response = ctx.getResponse<FastifyReply>();

    let status = HttpStatus.INTERNAL_SERVER_ERROR;
    let reason: any;

    if (exception instanceof HttpException) {
      status = exception.getStatus();
      reason = exception.getResponse();
    } else if (exception instanceof Error) {
      const cause = exception.cause as any;
      reason = {
        statusCode: status,
        error: cause?.name ?? exception.name,
        message: cause?.message ?? exception.message,
        code: cause?.code,
      };
    } else {
      reason = {
        statusCode: status,
        error: 'Unknown Error',
        message: String(exception),
      };
    }

    response.status(status).send({
      code: status,
      reason,
      status: reason.error ?? 'Error',
      data: null,
    });
  }
}
