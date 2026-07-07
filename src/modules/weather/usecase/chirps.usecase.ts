import { Injectable } from '@nestjs/common';

@Injectable()
export class ChirpsUsecase {
  calculateRainfallAnomaly(current30Days: number, historicalAverage: number) {
    if (historicalAverage === 0) return 0;

    return Number(
      ((current30Days - historicalAverage) / historicalAverage).toFixed(2),
    );
  }
}
