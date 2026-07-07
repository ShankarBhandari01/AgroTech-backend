import { Injectable } from '@nestjs/common';

@Injectable()
export class GdoUsecase {
  calculateRisk(spi: number, spei: number, cdi: number): number {
    let risk = 0;

    if (spi < -1) risk += 0.3;

    if (spei < -1) risk += 0.4;

    if (cdi > 0.5) risk += 0.3;

    return Math.min(Number(risk.toFixed(2)), 1);
  }
}
