import { Injectable } from '@nestjs/common';
import { PredictDto } from '../../dto/predict.dto';
import { Farmer } from '../../../farmers/dto/farmer.dto';
import { WeatherSnapshot } from '../../../weather/interface/weather-snapshot.interface';

@Injectable()
export class PredictionFeatureBuilder {
  toPredictDto(
    farmer: Farmer,
    extra: {
      farmerprofile: any;
      weather: WeatherSnapshot;
    },
  ): PredictDto {
    const value = {
      farmerId: farmer.id,
      yield_value: extra.farmerprofile.yieldValue,
      has_extension_access: extra.farmerprofile.hasExtensionAccess,
      household_max_education: extra.farmerprofile.householdMaxEducation,
      shock_level: extra.farmerprofile.shockLevel,
      received_assistance: extra.farmerprofile.receivedAssistance,
      used_fertilizer: extra.farmerprofile.usedFertilizer,

      land_size: this.parseFarmSize(farmer.farmSize),
      household_size: extra.farmerprofile.householdSize,
      zone: this.mapZone(farmer.state),

      transport_cost: extra.farmerprofile.transportCost,
      dependency_ratio: extra.farmerprofile.dependencyRatio,
      asset_score: extra.farmerprofile.assetScore,
      postharvest_activity_score: extra.farmerprofile.postharvestActivityScore,
      crop_loss_risk_score: 0,

      crop_diversity_score: this.computeCropDiversity(farmer.crops ?? []),

      digital_access_score: extra.farmerprofile.digitalAccessScore,
      has_veterinary_access: extra.farmerprofile.hasVeterinaryAccess,
      market_access_score: extra.farmerprofile.marketAccessScore,

      is_rural: 1,
      rainfall_anomaly: extra.weather.rainfallAnomaly,
      drought_risk: extra.weather.droughtRisk,

      cultivates_crops: farmer.crops?.length ?? 0,
      received_credit: extra.farmerprofile.receivedCredit,
      head_gender: extra.farmerprofile.headGender,
    };
    return value;
  }

  private parseFarmSize(farmSize: string): number {
    return parseFloat(farmSize); // improve later
  }

  private computeCropDiversity(crops: string[]): number {
    return crops.length;
  }

  private mapZone(state: string): number {
    const map: Record<string, number> = {
      Kaduna: 1,
      Kano: 2,
      Lagos: 3,
    };
    return map[state] ?? 0;
  }
}
