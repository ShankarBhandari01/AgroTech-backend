import { HttpException, HttpStatus } from '@nestjs/common';
import { AppException } from './AppException';

export class InternalServerException extends AppException {
  constructor(message: string) {
    super(message, HttpStatus.INTERNAL_SERVER_ERROR, 'Internal Server Error');
  }
}
