import { PredictPayload } from '../../modules/machine-learning/interfaces/prediction.interface';

export enum PredictionEvents {
  STARTED = 'prediction.started',
  REQUESTED = 'prediction.requested',
  COMPLETED = 'prediction.completed',
  FAILED = 'prediction.failed',
  PROCESSING = 'prediction.processing',
  HIGH_RISK_FARMER_DETECTED = 'HIGH_RISK_FARMER_DETECTED',
}

export interface PredictionFailedEvent {
  jobId: string;
  error: string;
}

export interface PredictionRequestedEvent {
  jobId: string;
  farmerId: string;
  payload: PredictPayload;
}
