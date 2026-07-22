import { Controller, Get, HttpCode, HttpStatus, Injectable } from '@nestjs/common';

@Controller()
export class SysController {
  constructor() {}
  @Get('/')
  @HttpCode(HttpStatus.OK)
  async getAllRoles() {
    return {
      message: 'System is healthy',
    };
  }
}
