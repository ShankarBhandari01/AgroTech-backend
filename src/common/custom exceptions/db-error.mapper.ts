import {
  BadRequestException,
  ConflictException,
  ServiceUnavailableException,
} from '@nestjs/common';

import { PostgresError } from 'postgres';
import { AppException } from './AppException';

function getRootCause(error: unknown): unknown {
  let current = error;

  while (
    current &&
    typeof current === 'object' &&
    'cause' in current &&
    current.cause
  ) {
    current = current.cause;
  }

  return current;
}

export function mapDatabaseError(error: unknown): never {
  const rootCause = getRootCause(error);

  // PostgreSQL errors
  if (rootCause instanceof PostgresError) {
    switch (rootCause.code) {
      case '23505':
        throw new ConflictException({
          message: 'Resource already exists',
          error: 'Conflict',
          statusCode: 409,
        });

      case '23503':
        throw new ConflictException({
          message: 'Referenced resource does not exist',
          error: 'Conflict',
          statusCode: 409,
        });

      case '23502':
        throw new BadRequestException({
          message: 'Required field is missing',
          error: 'Bad Request',
          statusCode: 400,
        });

      default:
        throw new AppException('Database query failed', 500, rootCause.message);
    }
  }

  // Network / connection failures
  if (rootCause instanceof Error && 'code' in rootCause) {
    const code = rootCause.code;

    switch (code) {
      case 'ECONNREFUSED':
        throw new ServiceUnavailableException({
          message: 'Database connection refused',
          error: 'Service Unavailable',
          statusCode: 503,
        });

      case 'ETIMEDOUT':
        throw new ServiceUnavailableException({
          message: 'Database connection timed out',
          error: 'Service Unavailable',
          statusCode: 503,
        });

      case 'ENOTFOUND':
        throw new ServiceUnavailableException({
          message: 'Database host not found',
          error: 'Service Unavailable',
          statusCode: 503,
        });
    }
  }

  // Unknown database error
  throw new AppException(
    'An unexpected database error occurred',
    500,
    error instanceof Error ? error.message : 'Internal Server Error',
  );
}
