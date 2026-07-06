import { ApiResponse } from '../types/apiResponse';

export function createResponse<T>(
  data: T,
  message = 'Success',
  meta?: Record<string, any>,
): ApiResponse<T> {
  return {
    success: true,
    message,
    data,
    meta,
    timestamp: new Date().toISOString(),
  };
}
