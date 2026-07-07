import { Global, Module } from '@nestjs/common';
import { WeatherService } from './service/weather.service';
import { NasaWeatherClient } from '../../integrations/weather/nasa/nasa-powerClient';
import { LoggerService } from '../../infrastructure/logger/logger.service';
import { OpenMeteoClient } from '../../integrations/weather/open-meteo/open-meteo.client';
import { NasaWeatherMapper } from './mapper/nasa-weather.mapper';
import { OpenMeteoMapper } from './mapper/open-meteo.mapper';
import { ChirpsUsecase } from './usecase/chirps.usecase';
import { GdoUsecase } from './usecase/gdo.usecase';
import { WeatherUsecase } from './usecase/weather.usecase';

@Global()
@Module({
  providers: [
    WeatherService,
    LoggerService,
    NasaWeatherClient,
    OpenMeteoClient,
    NasaWeatherMapper,
    OpenMeteoMapper,
    WeatherUsecase,
    ChirpsUsecase,
    GdoUsecase,
  ],
  exports: [WeatherService, OpenMeteoMapper, NasaWeatherMapper],
})
export class WeatherModule {}
