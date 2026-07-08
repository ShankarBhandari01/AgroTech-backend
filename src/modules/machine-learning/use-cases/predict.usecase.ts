import { Injectable } from '@nestjs/common';
import { PredictDto } from '../dto/predict.dto';
import { PredictionProducer } from '../../workers/prediction.producer';
import { Trace } from '../../../common/decorators/trace.decorator';
import { FarmerRepository } from '../../farmers/repository/farmer.repository';
import { PredictionFeatureBuilder } from '../feature-engineering/mapper/farmer-to-predict-dto.mapper';
import { WeatherService } from '../../weather/service/weather.service';

@Injectable()
export class PredictUseCase {
  constructor(
    private readonly farmerRepo: FarmerRepository,
    private readonly farmerFeatureMapper: PredictionFeatureBuilder,
    private readonly predictionProducer: PredictionProducer,
    private readonly weatherService: WeatherService,
  ) {}
  @Trace('PredictUseCase.createPrediction')
  async execute(farmerId: string) {
    const farmer = await this.farmerRepo.getFarmerById(farmerId);
    if (!farmer) {
      throw new Error('Farmer not found');
    }
    const farmerMlProfile =
      await this.farmerRepo.getFarmerMlProfileByFarmerId(farmerId);
    if (!farmerMlProfile) {
      throw new Error('Farmer ML profile not found');
    }
    // for prediction, we need to fetch the latest weather data for the farmer's location
    // we need to store the latest weather data in weathersnapshot table and then use it for prediction
    // latest weather data can be fetched from weather service
    //  const latestWeatherData = await this.weatherService.getNasaWeatherData(
    //   farmer.latitude!,
    //  farmer.longitude!,
    // );
    // this class will give us the weather
    //  forecast for the next 7 days,
    //  we can use this data to predict the crop yield for the next 7 days
    const openMeteoWeatherData =
      await this.weatherService.getOpenMeteoWeatherData(
        farmer.latitude!,
        farmer.longitude!,
      );

    if (!openMeteoWeatherData) {
      throw new Error('Open Meteo weather data not found');
    }
    const extra = {
      farmerprofile: farmerMlProfile,
      weather: openMeteoWeatherData,
    };
    const predictDto = this.farmerFeatureMapper.toPredictDto(farmer, extra);
    
    return this.enqueuePrediction(predictDto);
  }

  private calculateRainfallAnomaly(
    currentRainfall: number,
    historicalAverage: number,
  ): number {
    if (historicalAverage <= 0) return 0;

    return Number(
      ((currentRainfall - historicalAverage) / historicalAverage).toFixed(2),
    );
  }

  @Trace('PredictUseCase.enqueuePrediction')
  private async enqueuePrediction(dto: PredictDto) {
    const job = await this.predictionProducer.enqueuePrediction(dto);
    return {
      jobId: job.id,
      status: 'queued',
    };
  }

  @Trace('PredictUseCase.getPredictionStatus')
  async getPredictionStatus(jobId: string) {
    const status = await this.predictionProducer.getPredictionStatus(jobId);
    return {
      jobId,
      status,
    };
  }
}
