import { Type } from 'class-transformer';
import { IsNumber, IsString } from 'class-validator';
import { ApiProperty } from '@nestjs/swagger';

export class PredictDto {
  @Type(() => String)
  @ApiProperty()
  @IsString()
  farmerId: string;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  yield_value: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  has_extension_access: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  household_max_education: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  shock_level: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  received_assistance: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  used_fertilizer: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  land_size: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  household_size: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  zone: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  transport_cost: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  dependency_ratio: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  asset_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  postharvest_activity_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  crop_loss_risk_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  crop_diversity_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  digital_access_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  has_veterinary_access: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  market_access_score: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  is_rural: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  rainfall_anomaly: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber({ maxDecimalPlaces: 2 })
  drought_risk: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  cultivates_crops: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  received_credit: number;

  @Type(() => Number)
  @ApiProperty()
  @IsNumber()
  head_gender: number;

  constructor(
    farmerId: string,
    yield_value: number,
    has_extension_access: number,
    household_max_education: number,
    shock_level: number,
    received_assistance: number,
    used_fertilizer: number,
    land_size: number,
    household_size: number,
    zone: number,
    transport_cost: number,
    dependency_ratio: number,
    asset_score: number,
    postharvest_activity_score: number,
    crop_loss_risk_score: number,
    crop_diversity_score: number,
    digital_access_score: number,
    has_veterinary_access: number,
    market_access_score: number,
    is_rural: number,
    rainfall_anomaly: number,
    drought_risk: number,
    cultivates_crops: number,
    received_credit: number,
    head_gender: number,
  ) {
    this.farmerId = farmerId;
    this.yield_value = yield_value;
    this.has_extension_access = has_extension_access;
    this.household_max_education = household_max_education;
    this.shock_level = shock_level;
    this.received_assistance = received_assistance;
    this.used_fertilizer = used_fertilizer;
    this.land_size = land_size;
    this.household_size = household_size;
    this.zone = zone;
    this.transport_cost = transport_cost;
    this.dependency_ratio = dependency_ratio;
    this.asset_score = asset_score;
    this.postharvest_activity_score = postharvest_activity_score;
    this.crop_loss_risk_score = crop_loss_risk_score;
    this.crop_diversity_score = crop_diversity_score;
    this.digital_access_score = digital_access_score;
    this.has_veterinary_access = has_veterinary_access;
    this.market_access_score = market_access_score;
    this.is_rural = is_rural;
    this.rainfall_anomaly = rainfall_anomaly;
    this.drought_risk = drought_risk;
    this.cultivates_crops = cultivates_crops;
    this.received_credit = received_credit;
    this.head_gender = head_gender;
  }
}
