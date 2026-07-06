import {PredictionProbabilities} from '../interfaces/prediction.interface';
export class PredictionResponseDto {
  prediction: number;
  priority_label: string;
  risk_score_percent: number;

  probabilities: PredictionProbabilities;
  top_risk_factors: string[];

  constructor(
    prediction: number,
    priority_label: string,
    risk_score_percent: number,
    probabilities: PredictionProbabilities,
    top_risk_factors: string[],
  ) {
    this.prediction = prediction;
    this.priority_label = priority_label;
    this.risk_score_percent = risk_score_percent;
    this.probabilities = probabilities;
    this.top_risk_factors = top_risk_factors;
  }
}