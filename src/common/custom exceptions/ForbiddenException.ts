import { HttpStatus } from '@nestjs/common';
import { AppException } from './AppException';
export class ForbiddenException extends AppException {
  constructor() {
    super('Forbidden', HttpStatus.FORBIDDEN, 'Forbidden');
  }
}