import { Injectable } from '@nestjs/common';
import { WeatherService } from '../service/weather.service';
import { ChirpsUsecase } from './chirps.usecase';
import { GdoUsecase } from './gdo.usecase';
import { WeatherSnapshot } from '../interface/weather-snapshot.interface';

@Injectable()
export class WeatherUsecase {
  constructor(
    private readonly chirps: ChirpsUsecase,
    private readonly gdo: GdoUsecase,
  ) {}

}
