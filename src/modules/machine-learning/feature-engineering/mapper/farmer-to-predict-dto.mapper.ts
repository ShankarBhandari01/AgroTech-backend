import { Injectable } from '@nestjs/common';
import { PredictDto } from '../../dto/predict.dto';
import { Farmer } from '../../../farmers/dto/farmer.dto';

@Injectable()
export class PredictionFeatureBuilder {
  toPredictDto(farmer: Farmer, extra: any): PredictDto {
    return {
      yield_value: extra.yield_value,
      has_extension_access: extra.has_extension_access,
      household_max_education: extra.household_max_education,
      shock_level: extra.shock_level,
      received_assistance: extra.received_assistance,
      used_fertilizer: extra.used_fertilizer,

      land_size: this.parseFarmSize(farmer.farmSize),
      household_size: extra.household_size,
      zone: this.mapZone(farmer.state),

      transport_cost: extra.transport_cost,
      dependency_ratio: extra.dependency_ratio,
      asset_score: extra.asset_score,
      postharvest_activity_score: extra.postharvest_activity_score,
      crop_loss_risk_score: extra.crop_loss_risk_score,

      crop_diversity_score: this.computeCropDiversity(farmer.crops ?? []),

      digital_access_score: extra.digital_access_score,
      has_veterinary_access: extra.has_veterinary_access,
      market_access_score: extra.market_access_score,

      is_rural: 1,
      rainfall_anomaly: extra.rainfall_anomaly,
      drought_risk: extra.drought_risk,

      cultivates_crops: farmer.crops?.length ?? 0,
      received_credit: extra.received_credit,
      head_gender: extra.head_gender,
    };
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
