export interface PredictPayload {
  farmerId: string;
  modelName?: string;
  modelAlias?: string;
  
  // Legacy optional fields to prevent typescript errors in other parts of backend
  yield_value?: number;
  has_extension_access?: number;
  household_max_education?: number;
  shock_level?: number;
  received_assistance?: number;
  used_fertilizer?: number;
  land_size?: number;
  household_size?: number;
  zone?: number;
  transport_cost?: number;
  dependency_ratio?: number;
  asset_score?: number;
  postharvest_activity_score?: number;
  crop_loss_risk_score?: number;
  crop_diversity_score?: number;
  digital_access_score?: number;
  has_veterinary_access?: number;
  market_access_score?: number;
  is_rural?: number;
  rainfall_anomaly?: number;
  drought_risk?: number;
  cultivates_crops?: number;
  received_credit?: number;
  head_gender?: number;
}

export interface PredictionProbabilities {
  low: number;
  medium: number;
  high: number;
}

export interface PredictionResponse {
  prediction: number;
  priority_label: string;
  risk_score_percent: number;
  probabilities: PredictionProbabilities;
  top_risk_factors: string[];
}
