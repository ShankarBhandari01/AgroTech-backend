import { Global, Module } from '@nestjs/common';
import { MLService } from './ML/ML.client';
import { NasaWeatherClient } from './weather/nasa/nasa-powerClient';
import { OpenMeteoClient } from './weather/open-meteo/open-meteo.client';
import { SentinelClient } from './soil/sentinelNDVI/sentinel.client';
import { SoilClient } from './soil/soilgrids/soilgrids.client';

@Global()
@Module({
  providers: [
    MLService,
    NasaWeatherClient,
    OpenMeteoClient,
    SentinelClient,
    SoilClient,
  ],
  exports: [
    MLService,
    NasaWeatherClient,
    OpenMeteoClient,
    SentinelClient,
    SoilClient,
  ],
})
export class IntegrationModule {}
