import {
  ArgumentsHost,
  Catch,
  ExceptionFilter,
  HttpException,
  HttpStatus,
} from '@nestjs/common';
import { FastifyReply } from 'fastify';
import { InternalServerException } from './InternalServerException';

@Catch()
export class AllExceptionsFilter implements ExceptionFilter {
  catch(exception: unknown, host: ArgumentsHost) {
    console.error(exception);

    const ctx = host.switchToHttp();
    const response = ctx.getResponse<FastifyReply>();

    const status =
      exception instanceof HttpException
        ? exception.getStatus()
        : HttpStatus.INTERNAL_SERVER_ERROR;

    var message = {};
    if (exception instanceof HttpException) {
      message = exception.getResponse();
    } else {
      message = new InternalServerException(
        'Service is currently unavailable. Please try again later.',
      ).getResponse();
    }

    response.status(status).send({
      code: status,
      reason: message,
      status: message instanceof Object ? (message as any).error : message,
      data: null,
    });
  }
}
