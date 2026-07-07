import { Injectable } from '@nestjs/common';
import { HttpService } from '@nestjs/axios';
import { firstValueFrom } from 'rxjs';
import { AxiosError, AxiosRequestConfig } from 'axios';
import { LoggerService } from '../logger/logger.service';

@Injectable()
export class HttpClientService {
  constructor(
    private readonly http: HttpService,
    private readonly logger: LoggerService,
  ) {}

  async get<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    try {
      const { data } = await firstValueFrom(this.http.get<T>(url, config));

      return data;
    } catch (error: any) {
      this.logger.error(`GET ${url} failed`, error);

      const err = error as AxiosError;

      console.log(err.response?.status);
      console.log(err.response?.data);

      throw err;
    }
  }

  async post<T>(
    url: string,
    body: any,
    config?: AxiosRequestConfig,
  ): Promise<T> {
    try {
      const { data } = await firstValueFrom(
        this.http.post<T>(url, body, config),
      );

      return data;
    } catch (error: any) {
      this.logger.error(`POST ${url} failed`, error);

      throw error;
    }
  }

  async put<T>(
    url: string,
    body: any,
    config?: AxiosRequestConfig,
  ): Promise<T> {
    const { data } = await firstValueFrom(this.http.put<T>(url, body, config));

    return data;
  }

  async delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    const { data } = await firstValueFrom(this.http.delete<T>(url, config));

    return data;
  }
}
