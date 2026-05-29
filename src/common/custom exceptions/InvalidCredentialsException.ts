import { HttpStatus } from '@nestjs/common';
import { AppException } from './AppException';

export class InvalidCredentialsException extends AppException {
  constructor() {
    super('Invalid credentials', HttpStatus.UNAUTHORIZED, 'Unauthorized');
  }
}
